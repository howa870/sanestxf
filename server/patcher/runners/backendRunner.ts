import fs from 'fs';
import path from 'path';
import type {
  PatcherArtifactStream,
  PatcherJob,
  PatcherRunner,
  PatcherStartInput,
  PatcherStatus,
} from '../types';
import {
  contentTypeForArtifact,
  isValidArtifactName,
  isValidJobId,
  safeResolveUnder,
} from '../verify';

/**
 * Future standalone Java 21 Backend Server adapter.
 * Switch from GitHub Actions to this runner without changing UI or API routes by setting:
 *   PATCHER_RUNNER=backend
 *   PATCHER_BACKEND_URL=https://your-java-patcher-host.example
 *   PATCHER_BACKEND_TOKEN=<server-side-bearer-token>
 */
export class ExternalBackendRunner implements PatcherRunner {
  readonly kind = 'backend' as const;
  private readonly cacheDir: string;

  constructor(workRoot: string) {
    this.cacheDir = path.join(workRoot, 'backend_cache');
    fs.mkdirSync(this.cacheDir, { recursive: true });
  }

  private getConfig(): { baseUrl: string; token: string; host: string | null } {
    const raw = (process.env.PATCHER_BACKEND_URL || '').trim().replace(/\/+$/, '');
    const token = (process.env.PATCHER_BACKEND_TOKEN || '').trim();
    if (!raw) {
      return { baseUrl: '', token, host: null };
    }
    const parsed = new URL(raw);
    if (parsed.protocol !== 'https:' && parsed.protocol !== 'http:') {
      throw new Error('PATCHER_BACKEND_URL must use http:// or https://');
    }
    return { baseUrl: raw, token, host: parsed.host };
  }

  private authHeaders(token: string): Record<string, string> {
    const headers: Record<string, string> = {
      Accept: 'application/json',
    };
    if (token) {
      headers.Authorization = `Bearer ${token}`;
    }
    return headers;
  }

  async getStatus(): Promise<PatcherStatus> {
    const { baseUrl, token, host } = this.getConfig();
    if (!baseUrl) {
      return {
        runner: this.kind,
        availableRunners: ['github-actions', 'backend'],
        ready: false,
        message: 'External Java 21 backend is not configured (set PATCHER_BACKEND_URL on the server).',
        backend: {
          configured: false,
          endpointHost: null,
          tokenConfigured: Boolean(token),
        },
        latestJob: null,
      };
    }

    try {
      const res = await fetch(`${baseUrl}/status`, {
        headers: this.authHeaders(token),
        signal: AbortSignal.timeout(10000),
      });
      if (!res.ok) {
        throw new Error(`Backend status returned HTTP ${res.status}`);
      }
      const data = (await res.json()) as {
        ready?: boolean;
        javaVersion?: string;
        patcherVersion?: string;
        message?: string;
        latestJob?: PatcherJob | null;
      };
      return {
        runner: this.kind,
        availableRunners: ['github-actions', 'backend'],
        ready: Boolean(data.ready),
        message: data.message || (data.ready ? 'Java 21 backend ready.' : 'Java 21 backend not ready.'),
        backend: {
          configured: true,
          endpointHost: host,
          tokenConfigured: Boolean(token),
          javaVersion: data.javaVersion,
          patcherVersion: data.patcherVersion,
        },
        latestJob: data.latestJob ?? null,
      };
    } catch (err) {
      return {
        runner: this.kind,
        availableRunners: ['github-actions', 'backend'],
        ready: false,
        message: err instanceof Error ? err.message : String(err),
        backend: {
          configured: true,
          endpointHost: host,
          tokenConfigured: Boolean(token),
        },
        latestJob: null,
      };
    }
  }

  async startJob(input: PatcherStartInput): Promise<PatcherJob> {
    const { baseUrl, token } = this.getConfig();
    if (!baseUrl) {
      throw new Error('PATCHER_BACKEND_URL is not configured on the server.');
    }

    const form = new FormData();
    form.append('sourceMode', input.sourceMode);
    if (input.patcherTag) form.append('patcherTag', input.patcherTag);
    if (input.uploadedFilePath && input.uploadedOriginalName) {
      const bytes = fs.readFileSync(input.uploadedFilePath);
      form.append(
        'payload',
        new Blob([bytes]),
        path.basename(input.uploadedOriginalName),
      );
    }

    const res = await fetch(`${baseUrl}/jobs`, {
      method: 'POST',
      headers: this.authHeaders(token),
      body: form,
      signal: AbortSignal.timeout(120000),
    });
    if (!res.ok) {
      const text = (await res.text()).slice(0, 400);
      throw new Error(`Backend rejected job (${res.status}): ${text}`);
    }
    return (await res.json()) as PatcherJob;
  }

  async getJob(jobId: string): Promise<PatcherJob | null> {
    if (!isValidJobId(jobId)) return null;
    const { baseUrl, token } = this.getConfig();
    if (!baseUrl) return null;
    const res = await fetch(`${baseUrl}/jobs/${jobId}`, {
      headers: this.authHeaders(token),
      signal: AbortSignal.timeout(15000),
    });
    if (res.status === 404) return null;
    if (!res.ok) {
      throw new Error(`Backend returned HTTP ${res.status}`);
    }
    return (await res.json()) as PatcherJob;
  }

  async listJobs(): Promise<PatcherJob[]> {
    const { baseUrl, token } = this.getConfig();
    if (!baseUrl) return [];
    const res = await fetch(`${baseUrl}/jobs`, {
      headers: this.authHeaders(token),
      signal: AbortSignal.timeout(15000),
    });
    if (!res.ok) return [];
    return (await res.json()) as PatcherJob[];
  }

  async openArtifact(jobId: string, filename: string): Promise<PatcherArtifactStream | null> {
    if (!isValidJobId(jobId) || !isValidArtifactName(filename)) return null;
    const { baseUrl, token } = this.getConfig();
    if (!baseUrl) return null;

    const targetDir = safeResolveUnder(this.cacheDir, jobId);
    const targetFile = safeResolveUnder(targetDir, filename);
    if (!fs.existsSync(targetFile)) {
      const res = await fetch(`${baseUrl}/jobs/${jobId}/artifacts/${filename}`, {
        headers: this.authHeaders(token),
        signal: AbortSignal.timeout(120000),
      });
      if (!res.ok) return null;
      fs.mkdirSync(targetDir, { recursive: true });
      fs.writeFileSync(targetFile, Buffer.from(await res.arrayBuffer()));
    }

    return {
      filePath: targetFile,
      filename,
      contentType: contentTypeForArtifact(filename),
    };
  }

  async cancelJob(jobId: string): Promise<PatcherJob | null> {
    if (!isValidJobId(jobId)) return null;
    const { baseUrl, token } = this.getConfig();
    if (!baseUrl) throw new Error('PATCHER_BACKEND_URL is not configured on the server.');
    const res = await fetch(`${baseUrl}/jobs/${jobId}/cancel`, {
      method: 'POST',
      headers: this.authHeaders(token),
      signal: AbortSignal.timeout(15000),
    });
    if (res.status === 404) return null;
    if (!res.ok) throw new Error(`Backend cancel failed (${res.status})`);
    return (await res.json()) as PatcherJob;
  }
}
