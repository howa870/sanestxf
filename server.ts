import 'dotenv/config';
import express, { type Request, type Response } from 'express';
import fs from 'fs';
import multer from 'multer';
import path from 'path';
import { fileURLToPath } from 'url';
import {
  createPatcherRunner,
  resolveActiveRunnerKind,
  type PatcherRunner,
  type PatcherRunnerKind,
  type PatcherSourceMode,
} from './server/patcher/index.ts';
import {
  isValidArtifactName,
  isValidJobId,
  isValidPatcherTag,
} from './server/patcher/verify.ts';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = Number(process.env.PORT || 3000);
const WORK_ROOT = path.resolve(__dirname, 'safsata_csrc_work');
const UPLOADS_DIR = path.join(WORK_ROOT, 'uploads');

fs.mkdirSync(UPLOADS_DIR, { recursive: true });

let cachedRunnerKind: PatcherRunnerKind | null = null;
let cachedRunner: PatcherRunner | null = null;

function getRunner(): PatcherRunner {
  const active = resolveActiveRunnerKind();
  if (!cachedRunner || cachedRunnerKind !== active) {
    cachedRunnerKind = active;
    cachedRunner = createPatcherRunner(WORK_ROOT);
  }
  return cachedRunner;
}

const upload = multer({
  dest: UPLOADS_DIR,
  limits: {
    fileSize: 80 * 1024 * 1024, // 80 MB max
  },
  fileFilter: (_req, file, cb) => {
    const ext = path.extname(file.originalname || '').toLowerCase();
    if (ext === '.zip' || ext === '.apk') {
      cb(null, true);
    } else {
      cb(new Error('Only .zip or .apk files are accepted.'));
    }
  },
});

function handleOptionalUpload(req: Request, res: Response, next: (err?: unknown) => void): void {
  const contentType = req.headers['content-type'] || '';
  if (contentType.includes('multipart/form-data')) {
    upload.single('payload')(req, res, next);
  } else {
    next();
  }
}

function parseSourceMode(raw: unknown): PatcherSourceMode {
  if (raw === 'upload' || raw === 'build_repo' || raw === 'latest_payload') {
    return raw;
  }
  return 'latest_payload';
}

function cleanupTempFile(filePath?: string): void {
  if (!filePath) return;
  try {
    if (fs.existsSync(filePath)) fs.unlinkSync(filePath);
  } catch {
    // ignore cleanup failures
  }
}

async function startServer() {
  const app = express();
  app.disable('x-powered-by');
  app.use(express.json({ limit: '1mb' }));

  // =========================================================================
  // Unified Patcher API (GitHub Actions default, switchable to Java Backend)
  // =========================================================================

  app.get('/api/patcher/status', async (_req: Request, res: Response) => {
    try {
      const status = await getRunner().getStatus();
      res.json(status);
    } catch (err) {
      const message = err instanceof Error ? err.message : String(err);
      res.status(500).json({
        runner: resolveActiveRunnerKind(),
        availableRunners: ['github-actions', 'backend'],
        ready: false,
        message,
        latestJob: null,
      });
    }
  });

  app.get('/api/patcher/jobs', async (_req: Request, res: Response) => {
    try {
      const jobs = await getRunner().listJobs();
      res.json({ ok: true, jobs });
    } catch (err) {
      const message = err instanceof Error ? err.message : String(err);
      res.status(500).json({ ok: false, error: message, jobs: [] });
    }
  });

  app.post('/api/patcher/jobs', (req: Request, res: Response) => {
    handleOptionalUpload(req, res, async (uploadErr: unknown) => {
      if (uploadErr) {
        const msg = uploadErr instanceof Error ? uploadErr.message : String(uploadErr);
        res.status(400).json({ ok: false, error: msg });
        return;
      }

      const file = req.file;
      try {
        const sourceMode = file
          ? 'upload'
          : parseSourceMode((req.body as { sourceMode?: unknown } | undefined)?.sourceMode);
        const rawTag = String(
          (req.body as { patcherTag?: unknown } | undefined)?.patcherTag || 'latest',
        ).trim();

        if (!isValidPatcherTag(rawTag)) {
          res.status(400).json({
            ok: false,
            error: 'Invalid patcherTag. Use "latest" or a version tag such as "v4.7.0".',
          });
          return;
        }

        if (sourceMode === 'upload' && !file) {
          res.status(400).json({ ok: false, error: 'Please upload a .zip or .apk file.' });
          return;
        }

        const job = await getRunner().startJob({
          sourceMode,
          patcherTag: rawTag,
          uploadedFilePath: file?.path,
          uploadedOriginalName: file?.originalname,
        });

        res.status(202).json({ ok: true, job });
      } catch (err) {
        const message = err instanceof Error ? err.message : String(err);
        res.status(500).json({ ok: false, error: message });
      } finally {
        cleanupTempFile(file?.path);
      }
    });
  });

  app.get('/api/patcher/jobs/:jobId', async (req: Request, res: Response) => {
    const jobId = String(req.params.jobId || '');
    if (!isValidJobId(jobId)) {
      res.status(400).json({ ok: false, error: 'Invalid job ID.' });
      return;
    }
    try {
      const job = await getRunner().getJob(jobId);
      if (!job) {
        res.status(404).json({ ok: false, error: 'Job not found.' });
        return;
      }
      res.json({ ok: true, job });
    } catch (err) {
      const message = err instanceof Error ? err.message : String(err);
      res.status(500).json({ ok: false, error: message });
    }
  });

  app.post('/api/patcher/jobs/:jobId/cancel', async (req: Request, res: Response) => {
    const jobId = String(req.params.jobId || '');
    if (!isValidJobId(jobId)) {
      res.status(400).json({ ok: false, error: 'Invalid job ID.' });
      return;
    }
    try {
      const job = await getRunner().cancelJob(jobId);
      if (!job) {
        res.status(404).json({ ok: false, error: 'Job not found.' });
        return;
      }
      res.json({ ok: true, job });
    } catch (err) {
      const message = err instanceof Error ? err.message : String(err);
      res.status(500).json({ ok: false, error: message });
    }
  });

  app.get('/api/patcher/jobs/:jobId/artifacts/:filename', async (req: Request, res: Response) => {
    const jobId = String(req.params.jobId || '');
    const filename = String(req.params.filename || '');
    if (!isValidJobId(jobId) || !isValidArtifactName(filename)) {
      res.status(400).json({ ok: false, error: 'Invalid artifact download request.' });
      return;
    }
    try {
      const streamInfo = await getRunner().openArtifact(jobId, filename);
      if (!streamInfo) {
        res.status(404).json({ ok: false, error: 'Artifact not found or not yet verified.' });
        return;
      }
      res.setHeader('Content-Disposition', `attachment; filename="${streamInfo.filename}"`);
      res.setHeader('Content-Type', streamInfo.contentType);
      res.sendFile(streamInfo.filePath);
    } catch (err) {
      const message = err instanceof Error ? err.message : String(err);
      res.status(500).json({ ok: false, error: message });
    }
  });

  // =========================================================================
  // Backwards-compatible /api/csrc/* routes delegating to unified Patcher API
  // =========================================================================

  app.get('/api/csrc/status', async (_req: Request, res: Response) => {
    try {
      const status = await getRunner().getStatus();
      res.json({
        ready: status.ready,
        runner: status.runner,
        message: status.message,
        github: status.github,
        backend: status.backend,
        latestJob: status.latestJob,
      });
    } catch (err) {
      const message = err instanceof Error ? err.message : String(err);
      res.status(500).json({
        ready: false,
        runner: resolveActiveRunnerKind(),
        message,
        latestJob: null,
      });
    }
  });

  app.post('/api/csrc/extract', (req: Request, res: Response) => {
    upload.single('payload')(req, res, async (uploadErr: unknown) => {
      if (uploadErr) {
        const msg = uploadErr instanceof Error ? uploadErr.message : String(uploadErr);
        res.status(400).json({ ok: false, error: msg });
        return;
      }

      const file = req.file;
      if (!file) {
        res.status(400).json({ ok: false, error: 'No file uploaded.' });
        return;
      }

      try {
        const job = await getRunner().startJob({
          sourceMode: 'upload',
          patcherTag: 'latest',
          uploadedFilePath: file.path,
          uploadedOriginalName: file.originalname,
        });
        res.status(202).json({ ok: true, job, result: job });
      } catch (err) {
        const message = err instanceof Error ? err.message : String(err);
        res.status(500).json({ ok: false, error: message });
      } finally {
        cleanupTempFile(file.path);
      }
    });
  });

  app.get('/api/csrc/download/:jobId/:filename', async (req: Request, res: Response) => {
    const jobId = String(req.params.jobId || '');
    const filename = String(req.params.filename || '');
    if (!isValidJobId(jobId) || !isValidArtifactName(filename)) {
      res.status(400).json({ ok: false, error: 'Invalid download request.' });
      return;
    }
    try {
      const streamInfo = await getRunner().openArtifact(jobId, filename);
      if (!streamInfo) {
        res.status(404).json({ ok: false, error: 'File not found.' });
        return;
      }
      res.setHeader('Content-Disposition', `attachment; filename="${streamInfo.filename}"`);
      res.setHeader('Content-Type', streamInfo.contentType);
      res.sendFile(streamInfo.filePath);
    } catch (err) {
      const message = err instanceof Error ? err.message : String(err);
      res.status(500).json({ ok: false, error: message });
    }
  });

  if (process.env.NODE_ENV === 'production') {
    const distDir = path.resolve(__dirname, 'dist');
    app.use(express.static(distDir));
    app.get('*', (_req, res) => {
      res.sendFile(path.join(distDir, 'index.html'));
    });
  } else {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  }

  app.listen(PORT, '0.0.0.0', () => {
    console.log(
      `SAFSATA server listening on http://0.0.0.0:${PORT} (runner=${resolveActiveRunnerKind()})`,
    );
  });
}

startServer().catch((err) => {
  console.error('Failed to start server:', err);
  process.exit(1);
});
