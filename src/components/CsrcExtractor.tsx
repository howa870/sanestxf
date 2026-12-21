import {
  AlertCircle,
  CheckCircle2,
  Clock,
  Download,
  ExternalLink,
  FileArchive,
  FileCode2,
  FileText,
  GitBranch,
  Hammer,
  Loader2,
  Package,
  Play,
  RefreshCw,
  Server,
  ShieldCheck,
  Smartphone,
  Upload,
  XCircle,
} from 'lucide-react';
import { useCallback, useEffect, useRef, useState } from 'react';
import type { PreviewLang } from '../data/safsataData';

type PatcherRunnerKind = 'github-actions' | 'backend';
type PatcherSourceMode = 'latest_payload' | 'build_repo' | 'upload';
type PatcherJobStatus = 'queued' | 'in_progress' | 'completed' | 'failed' | 'cancelled';

interface PatcherStep {
  name: string;
  status: 'queued' | 'in_progress' | 'completed' | 'skipped' | 'failed';
  conclusion: string | null;
}

interface PatcherArtifactMeta {
  name: string;
  sizeBytes: number;
  sha256: string;
  valid: boolean;
  details: string;
  downloadUrl: string;
}

interface PatcherJob {
  jobId: string;
  runner: PatcherRunnerKind;
  sourceMode: PatcherSourceMode;
  patcherTag: string;
  status: PatcherJobStatus;
  conclusion: string | null;
  createdAt: string;
  updatedAt: string;
  uploadedName?: string;
  apkName?: string;
  apkSizeBytes?: number;
  patcherResolvedVersion?: string;
  runId?: number;
  runUrl?: string;
  steps: PatcherStep[];
  files: PatcherArtifactMeta[];
  bundleUrl?: string;
  bundleSizeBytes?: number;
  apkUrl?: string;
  apkArtifactSizeBytes?: number;
  logUrl?: string;
  patcherLog?: string;
  markerChecks: { name: string; found: boolean }[];
  verified: boolean;
  error?: string;
}

interface PatcherStatus {
  runner: PatcherRunnerKind;
  availableRunners: PatcherRunnerKind[];
  ready: boolean;
  message: string;
  github?: {
    repo: string;
    branch: string;
    workflowFile: string;
    repoAccessible: boolean;
    repoPrivate: boolean | null;
    workflowInstalled: boolean;
    payloadWorkflowInstalled: boolean;
    tokenConfigured: boolean;
    latestPayloadRunId: number | null;
    latestPayloadRunAt: string | null;
  };
  backend?: {
    configured: boolean;
    endpointHost: string | null;
    tokenConfigured: boolean;
    javaVersion?: string;
    patcherVersion?: string;
  };
  latestJob: PatcherJob | null;
}

function fmtSize(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

function isSafeDownloadUrl(url?: string): boolean {
  return Boolean(url && url.startsWith('/api/'));
}

function isSafeExternalUrl(url?: string): boolean {
  if (!url) return false;
  try {
    const u = new URL(url);
    return u.protocol === 'https:' && u.hostname === 'github.com';
  } catch {
    return false;
  }
}

export function CsrcExtractor({ lang }: { lang: PreviewLang }) {
  const isAr = lang === 'ar';
  const inputRef = useRef<HTMLInputElement>(null);

  const [status, setStatus] = useState<PatcherStatus | null>(null);
  const [statusErr, setStatusErr] = useState<string | null>(null);
  const [sourceMode, setSourceMode] = useState<PatcherSourceMode>('latest_payload');
  const [patcherTag, setPatcherTag] = useState('latest');
  const [selectedFile, setSelectedFile] = useState<File | null>(null);

  const [submitting, setSubmitting] = useState(false);
  const [uploadPct, setUploadPct] = useState(0);
  const [error, setError] = useState<string | null>(null);

  const [activeJob, setActiveJob] = useState<PatcherJob | null>(null);
  const [recentJobs, setRecentJobs] = useState<PatcherJob[]>([]);
  const [downloadingFile, setDownloadingFile] = useState<string | null>(null);

  const downloadArtifact = useCallback(
    async (url: string, filename: string) => {
      if (!isSafeDownloadUrl(url)) return;
      setError(null);
      setDownloadingFile(filename);
      try {
        const resp = await fetch(url, { credentials: 'same-origin' });
        if (!resp.ok) {
          let detail = `HTTP ${resp.status}`;
          try {
            const body = (await resp.json()) as { error?: string };
            if (body?.error) detail = body.error;
          } catch {
            if (resp.status === 403) {
              detail = isAr
                ? 'تعذّر الوصول للملف (403). افتح المعاينة بنفس حساب Google المالك للتطبيق أو نزّل الملف مباشرة من صفحة GitHub Actions.'
                : 'Access denied (403). Open the preview with the owner Google account or download from GitHub Actions.';
            }
          }
          throw new Error(detail);
        }
        const blob = await resp.blob();
        const objectUrl = URL.createObjectURL(blob);
        const link = document.createElement('a');
        link.href = objectUrl;
        link.download = filename;
        link.rel = 'noopener';
        document.body.appendChild(link);
        link.click();
        link.remove();
        window.setTimeout(() => URL.revokeObjectURL(objectUrl), 10_000);
      } catch (err) {
        setError(err instanceof Error ? err.message : String(err));
      } finally {
        setDownloadingFile(null);
      }
    },
    [isAr],
  );

  const loadStatusAndJobs = useCallback(async () => {
    setStatusErr(null);
    try {
      const [sResp, jResp] = await Promise.all([
        fetch('/api/patcher/status'),
        fetch('/api/patcher/jobs'),
      ]);
      if (!sResp.ok) throw new Error(`HTTP ${sResp.status}`);
      const sData = (await sResp.json()) as PatcherStatus;
      setStatus(sData);

      if (jResp.ok) {
        const jData = (await jResp.json()) as { ok: boolean; jobs?: PatcherJob[] };
        if (jData.ok && Array.isArray(jData.jobs)) {
          setRecentJobs(jData.jobs);
          setActiveJob((prev) => {
            if (!prev) return jData.jobs?.[0] ?? sData.latestJob ?? null;
            const refreshed = jData.jobs?.find((j) => j.jobId === prev.jobId);
            return refreshed ?? prev;
          });
        }
      } else if (sData.latestJob) {
        setActiveJob((prev) => prev ?? sData.latestJob);
      }
    } catch (err) {
      setStatusErr(err instanceof Error ? err.message : String(err));
    }
  }, []);

  useEffect(() => {
    void loadStatusAndJobs();
  }, [loadStatusAndJobs]);

  // Poll active job status from real backend/GitHub Actions
  useEffect(() => {
    if (!activeJob) return;
    if (activeJob.status !== 'queued' && activeJob.status !== 'in_progress') return;

    const timer = window.setInterval(async () => {
      try {
        const resp = await fetch(`/api/patcher/jobs/${activeJob.jobId}`);
        if (!resp.ok) return;
        const data = (await resp.json()) as { ok: boolean; job?: PatcherJob };
        if (data.ok && data.job) {
          setActiveJob(data.job);
          setRecentJobs((prev) => {
            const exists = prev.some((j) => j.jobId === data.job!.jobId);
            return exists
              ? prev.map((j) => (j.jobId === data.job!.jobId ? data.job! : j))
              : [data.job!, ...prev];
          });
        }
      } catch {
        // Keep last known state during transient network hiccups
      }
    }, 4000);

    return () => window.clearInterval(timer);
  }, [activeJob]);

  const startJob = () => {
    setError(null);
    if (sourceMode === 'upload') {
      if (!selectedFile) {
        setError(
          isAr
            ? 'اختر ملف ZIP أو APK من هاتفك أولاً.'
            : 'Please select a .zip or .apk file first.',
        );
        return;
      }
      const lower = selectedFile.name.toLowerCase();
      if (!lower.endsWith('.zip') && !lower.endsWith('.apk')) {
        setError(isAr ? 'الملفات المدعومة فقط: .zip أو .apk' : 'Only .zip or .apk files are supported.');
        return;
      }

      setSubmitting(true);
      setUploadPct(0);

      const form = new FormData();
      form.append('sourceMode', 'upload');
      form.append('patcherTag', patcherTag.trim() || 'latest');
      form.append('payload', selectedFile);

      const xhr = new XMLHttpRequest();
      xhr.open('POST', '/api/patcher/jobs', true);
      xhr.upload.onprogress = (ev) => {
        if (ev.lengthComputable) {
          setUploadPct(Math.round((ev.loaded / ev.total) * 100));
        }
      };
      xhr.onload = () => {
        setSubmitting(false);
        try {
          const parsed = JSON.parse(xhr.responseText) as {
            ok: boolean;
            job?: PatcherJob;
            error?: string;
          };
          if (xhr.status >= 200 && xhr.status < 300 && parsed.ok && parsed.job) {
            setActiveJob(parsed.job);
            setRecentJobs((prev) => [parsed.job!, ...prev.filter((j) => j.jobId !== parsed.job!.jobId)]);
            setSelectedFile(null);
            setError(null);
          } else {
            setError(parsed.error || `HTTP ${xhr.status}`);
          }
        } catch {
          setError(`HTTP ${xhr.status}: ${xhr.responseText.slice(0, 300)}`);
        }
      };
      xhr.onerror = () => {
        setSubmitting(false);
        setError(isAr ? 'تعذّر الاتصال بالخادم أثناء رفع الملف.' : 'Network error while uploading file.');
      };
      xhr.send(form);
      return;
    }

    setSubmitting(true);
    fetch('/api/patcher/jobs', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        sourceMode,
        patcherTag: patcherTag.trim() || 'latest',
      }),
    })
      .then(async (resp) => {
        const parsed = (await resp.json()) as {
          ok: boolean;
          job?: PatcherJob;
          error?: string;
        };
        if (resp.ok && parsed.ok && parsed.job) {
          setActiveJob(parsed.job);
          setRecentJobs((prev) => [parsed.job!, ...prev.filter((j) => j.jobId !== parsed.job!.jobId)]);
          setError(null);
        } else {
          setError(parsed.error || `HTTP ${resp.status}`);
        }
      })
      .catch((err) => {
        setError(err instanceof Error ? err.message : String(err));
      })
      .finally(() => {
        setSubmitting(false);
      });
  };

  const cancelActiveJob = async () => {
    if (!activeJob) return;
    setError(null);
    try {
      const resp = await fetch(`/api/patcher/jobs/${activeJob.jobId}/cancel`, {
        method: 'POST',
      });
      const data = (await resp.json()) as { ok: boolean; job?: PatcherJob; error?: string };
      if (resp.ok && data.ok && data.job) {
        setActiveJob(data.job);
        setRecentJobs((prev) => prev.map((j) => (j.jobId === data.job!.jobId ? data.job! : j)));
      } else {
        setError(data.error || `HTTP ${resp.status}`);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    }
  };

  const isRunning = activeJob?.status === 'queued' || activeJob?.status === 'in_progress';
  const runnerLabel =
    status?.runner === 'backend'
      ? isAr
        ? 'Backend مستقل (Java 21)'
        : 'Standalone Java 21 Backend'
      : 'GitHub Actions (Java 21)';

  const sourceOptions: {
    id: PatcherSourceMode;
    titleAr: string;
    titleEn: string;
    descAr: string;
    descEn: string;
    Icon: typeof Smartphone;
  }[] = [
    {
      id: 'latest_payload',
      titleAr: 'أحدث بناء على GitHub',
      titleEn: 'Latest GitHub Payload',
      descAr: 'الأسرع: يستخدم آخر APK ناجح من build_safsata_apk.yml',
      descEn: 'Fastest: reuses latest successful build artifact',
      Icon: GitBranch,
    },
    {
      id: 'build_repo',
      titleAr: 'بناء SAFSATA وتشغيل Patcher',
      titleEn: 'Build SAFSATA & Run',
      descAr: 'يبني APK من SAFSATA/ باستخدام JDK 21 ثم يشغّل csrc',
      descEn: 'Builds APK from SAFSATA/ via JDK 21 then runs csrc',
      Icon: Hammer,
    },
    {
      id: 'upload',
      titleAr: 'رفع ملف ZIP / APK من الهاتف',
      titleEn: 'Upload ZIP / APK',
      descAr: 'يرفع الملف مؤقتاً لـ GitHub Actions ثم يحذفه تلقائياً بعد الانتهاء',
      descEn: 'Stages uploaded archive temporarily & auto-cleans after run',
      Icon: Upload,
    },
  ];

  const statusBadge = (st: PatcherJobStatus, verified?: boolean) => {
    if (st === 'completed' && verified) {
      return (
        <span className="inline-flex items-center gap-1 rounded-full bg-[#30D158]/15 px-2.5 py-1 text-[11px] font-semibold text-[#30D158]">
          <CheckCircle2 className="h-3.5 w-3.5" />
          {isAr ? 'مكتمل ومحقّق' : 'Verified'}
        </span>
      );
    }
    if (st === 'in_progress') {
      return (
        <span className="inline-flex items-center gap-1 rounded-full bg-[#0A84FF]/15 px-2.5 py-1 text-[11px] font-semibold text-[#58A6FF]">
          <Loader2 className="h-3.5 w-3.5 animate-spin" />
          {isAr ? 'قيد التنفيذ' : 'Running'}
        </span>
      );
    }
    if (st === 'queued') {
      return (
        <span className="inline-flex items-center gap-1 rounded-full bg-amber-500/15 px-2.5 py-1 text-[11px] font-semibold text-amber-300">
          <Clock className="h-3.5 w-3.5" />
          {isAr ? 'في الانتظار' : 'Queued'}
        </span>
      );
    }
    if (st === 'cancelled') {
      return (
        <span className="inline-flex items-center gap-1 rounded-full bg-zinc-500/20 px-2.5 py-1 text-[11px] font-semibold text-zinc-300">
          <XCircle className="h-3.5 w-3.5" />
          {isAr ? 'ملغى' : 'Cancelled'}
        </span>
      );
    }
    return (
      <span className="inline-flex items-center gap-1 rounded-full bg-red-500/15 px-2.5 py-1 text-[11px] font-semibold text-red-300">
        <AlertCircle className="h-3.5 w-3.5" />
        {isAr ? 'فشل' : 'Failed'}
      </span>
    );
  };

  return (
    <section
      dir={isAr ? 'rtl' : 'ltr'}
      className="mx-auto max-w-3xl space-y-5"
      aria-label={isAr ? 'لوحة تشغيل SAFSATA Patcher' : 'SAFSATA Patcher Console'}
    >
      {/* Runner Status Card */}
      <div className="rounded-2xl border border-white/10 bg-[#141418] p-5 sm:p-6">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <div className="flex flex-wrap items-center gap-2">
              <h1 className="text-xl font-bold text-white sm:text-2xl">
                {isAr ? 'تشغيل SAFSATA Patcher' : 'SAFSATA Patcher Console'}
              </h1>
              <span className="inline-flex items-center gap-1.5 rounded-full border border-[#0A84FF]/40 bg-[#0A84FF]/15 px-2.5 py-0.5 text-[11px] font-semibold text-[#58A6FF]">
                <Server className="h-3 w-3" />
                {runnerLabel}
              </span>
            </div>
            <p className="mt-1.5 text-sm leading-relaxed text-zinc-400">
              {isAr
                ? 'ينفّذ ifl-patcher.jar (أمر csrc) عبر Java 21 داخل GitHub Actions مباشرة من هاتفك دون كمبيوتر، مع قابلية التبديل مستقبلاً إلى Backend مستقل عبر متغير بيئة واحد فقط.'
                : 'Runs real ifl-patcher.jar (csrc) on Java 21 via GitHub Actions directly from Android, with a unified runner layer ready to switch to a standalone Java 21 backend via one env var.'}
            </p>
          </div>
          <button
            type="button"
            onClick={() => void loadStatusAndJobs()}
            className="inline-flex items-center gap-1.5 rounded-xl border border-white/10 bg-[#202026] px-3 py-2 text-xs font-semibold text-zinc-200 transition-colors hover:bg-[#2a2a32]"
          >
            <RefreshCw className="h-3.5 w-3.5" />
            {isAr ? 'تحديث الحالة' : 'Refresh'}
          </button>
        </div>

        {/* Real status checks */}
        {status?.runner === 'backend' ? (
          <div className="mt-4 grid gap-2.5 sm:grid-cols-2">
            <div className="flex items-center gap-2.5 rounded-xl border border-white/10 bg-[#0B0B0F] px-3.5 py-2.5">
              {status.backend?.configured ? (
                <CheckCircle2 className="h-4 w-4 shrink-0 text-[#30D158]" />
              ) : (
                <AlertCircle className="h-4 w-4 shrink-0 text-amber-400" />
              )}
              <div className="min-w-0">
                <div className="text-xs font-semibold text-white">
                  {isAr ? 'خادم Backend' : 'Backend Endpoint'}
                </div>
                <div className="truncate text-[11px] text-zinc-400" dir="ltr">
                  {status.backend?.endpointHost || 'Not configured'}
                </div>
              </div>
            </div>
            <div className="flex items-center gap-2.5 rounded-xl border border-white/10 bg-[#0B0B0F] px-3.5 py-2.5">
              {status.ready ? (
                <CheckCircle2 className="h-4 w-4 shrink-0 text-[#30D158]" />
              ) : (
                <AlertCircle className="h-4 w-4 shrink-0 text-amber-400" />
              )}
              <div className="min-w-0">
                <div className="text-xs font-semibold text-white">Java 21 / Patcher</div>
                <div className="truncate text-[11px] text-zinc-400" dir="ltr">
                  {status.backend?.javaVersion || status.message}
                </div>
              </div>
            </div>
          </div>
        ) : (
          <div className="mt-4 grid gap-2.5 sm:grid-cols-3">
            <div className="flex items-center gap-2.5 rounded-xl border border-white/10 bg-[#0B0B0F] px-3.5 py-2.5">
              {status?.github?.repoAccessible ? (
                <CheckCircle2 className="h-4 w-4 shrink-0 text-[#30D158]" />
              ) : (
                <AlertCircle className="h-4 w-4 shrink-0 text-amber-400" />
              )}
              <div className="min-w-0">
                <div className="text-xs font-semibold text-white">
                  {isAr ? 'مستودع GitHub' : 'Repository'}
                </div>
                <div className="truncate text-[11px] text-zinc-400" dir="ltr">
                  {statusErr || status?.github?.repo || (isAr ? 'جارٍ الفحص...' : 'Checking...')}
                </div>
              </div>
            </div>

            <div className="flex items-center gap-2.5 rounded-xl border border-white/10 bg-[#0B0B0F] px-3.5 py-2.5">
              {status?.github?.workflowInstalled ? (
                <CheckCircle2 className="h-4 w-4 shrink-0 text-[#30D158]" />
              ) : (
                <AlertCircle className="h-4 w-4 shrink-0 text-amber-400" />
              )}
              <div className="min-w-0">
                <div className="text-xs font-semibold text-white">Workflow (JDK 21)</div>
                <div className="truncate text-[11px] text-zinc-400" dir="ltr">
                  {status
                    ? status.github?.workflowInstalled
                      ? status.github.workflowFile
                      : 'Pending push'
                    : isAr
                      ? 'جارٍ الفحص...'
                      : 'Checking...'}
                </div>
              </div>
            </div>

            <div className="flex items-center gap-2.5 rounded-xl border border-white/10 bg-[#0B0B0F] px-3.5 py-2.5">
              {status?.github?.tokenConfigured ? (
                <ShieldCheck className="h-4 w-4 shrink-0 text-[#30D158]" />
              ) : (
                <AlertCircle className="h-4 w-4 shrink-0 text-amber-400" />
              )}
              <div className="min-w-0">
                <div className="text-xs font-semibold text-white">
                  {isAr ? 'توكن الخادم' : 'Server Token'}
                </div>
                <div className="truncate text-[11px] text-zinc-400" dir="ltr">
                  {status
                    ? status.github?.tokenConfigured
                      ? 'Configured (server only)'
                      : 'GITHUB_TOKEN missing'
                    : isAr
                      ? 'جارٍ الفحص...'
                      : 'Checking...'}
                </div>
              </div>
            </div>
          </div>
        )}

        {/* Honest readiness notice when GitHub workflow or token is missing */}
        {status && !status.ready && (
          <div className="mt-3 rounded-xl border border-amber-500/30 bg-amber-950/30 p-3.5 text-xs leading-relaxed text-amber-200">
            <div className="font-bold text-amber-300">
              {isAr ? 'إجراء مطلوب قبل التشغيل الفعلي:' : 'Action required before running:'}
            </div>
            <p className="mt-1" dir="ltr">
              {status.message}
            </p>
            {status.runner === 'github-actions' && status.github && (
              <ul className="mt-2 list-disc space-y-1 ps-5 text-amber-100/90">
                {!status.github.workflowInstalled && (
                  <li>
                    {isAr
                      ? `ارفع التغييرات إلى GitHub حتى يظهر الملف .github/workflows/${status.github.workflowFile} في المستودع.`
                      : `Push this workspace to GitHub so .github/workflows/${status.github.workflowFile} is active.`}
                  </li>
                )}
                {!status.github.tokenConfigured && (
                  <li>
                    {isAr
                      ? 'أضف GITHUB_TOKEN في إعدادات الأسرار على الخادم فقط (لا تضعه في التطبيق أو الواجهة) بصلاحيتي Actions وContents.'
                      : 'Add GITHUB_TOKEN in server-side Secrets only (never in client/Android) with Actions and Contents write scopes.'}
                  </li>
                )}
              </ul>
            )}
          </div>
        )}

        {/* Existing payload build status */}
        {status?.github?.latestPayloadRunId && (
          <div className="mt-3 flex flex-wrap items-center justify-between gap-2 rounded-xl border border-white/10 bg-[#0B0B0F] px-3.5 py-2 text-[11px] text-zinc-300">
            <span>
              {isAr
                ? `آخر بناء APK جاهز على GitHub: #${status.github.latestPayloadRunId}`
                : `Latest ready APK payload run: #${status.github.latestPayloadRunId}`}
            </span>
            <a
              href={`https://github.com/${status.github.repo}/actions/runs/${status.github.latestPayloadRunId}`}
              target="_blank"
              rel="noopener noreferrer"
              className="inline-flex items-center gap-1 font-semibold text-[#58A6FF] hover:underline"
              dir="ltr"
            >
              GitHub Actions
              <ExternalLink className="h-3 w-3" />
            </a>
          </div>
        )}
      </div>

      {/* Start Job Card */}
      <div className="space-y-4 rounded-2xl border border-white/10 bg-[#141418] p-5 sm:p-6">
        <h2 className="text-base font-bold text-white">
          {isAr ? 'بدء مهمة Patcher جديدة' : 'Start New Patcher Job'}
        </h2>

        <div className="grid gap-2.5 sm:grid-cols-3">
          {sourceOptions.map(({ id, titleAr, titleEn, descAr, descEn, Icon }) => {
            const active = sourceMode === id;
            return (
              <button
                key={id}
                type="button"
                onClick={() => setSourceMode(id)}
                className={`rounded-xl border p-3.5 text-start transition-colors ${
                  active
                    ? 'border-[#0A84FF] bg-[#0A84FF]/12 text-white'
                    : 'border-white/10 bg-[#0B0B0F] text-zinc-300 hover:border-white/20'
                }`}
              >
                <Icon className={`h-4 w-4 ${active ? 'text-[#58A6FF]' : 'text-zinc-400'}`} />
                <div className="mt-2 text-xs font-bold">{isAr ? titleAr : titleEn}</div>
                <div className="mt-1 text-[11px] leading-snug text-zinc-400">
                  {isAr ? descAr : descEn}
                </div>
              </button>
            );
          })}
        </div>

        {/* Upload input when upload mode is active */}
        {sourceMode === 'upload' && (
          <div className="rounded-xl border border-dashed border-[#0A84FF]/50 bg-[#0E1624] p-5 text-center">
            <input
              ref={inputRef}
              type="file"
              accept=".zip,.apk,application/zip,application/vnd.android.package-archive"
              className="hidden"
              onChange={(e) => {
                setSelectedFile(e.target.files?.[0] ?? null);
                e.target.value = '';
              }}
            />
            <Smartphone className="mx-auto h-7 w-7 text-[#58A6FF]" />
            <div className="mt-2 text-xs font-semibold text-white">
              {selectedFile
                ? `${selectedFile.name} (${fmtSize(selectedFile.size)})`
                : isAr
                  ? 'اختر ملف SAFSATA-Patcher-Payload.zip أو APK من الهاتف (حتى 80 MB)'
                  : 'Choose a .zip or .apk from your phone (up to 80 MB)'}
            </div>
            <button
              type="button"
              onClick={() => inputRef.current?.click()}
              className="mt-3 inline-flex items-center gap-1.5 rounded-lg border border-[#0A84FF]/40 bg-[#0A84FF]/20 px-4 py-2 text-xs font-semibold text-white hover:bg-[#0A84FF]/30"
            >
              <Upload className="h-3.5 w-3.5" />
              {selectedFile
                ? isAr
                  ? 'تغيير الملف'
                  : 'Change File'
                : isAr
                  ? 'اختيار ملف'
                  : 'Select File'}
            </button>
          </div>
        )}

        {/* Patcher version tag */}
        <div className="flex flex-col gap-3 sm:flex-row sm:items-end">
          <div className="flex-1">
            <label
              htmlFor="patcher-tag-input"
              className="mb-1.5 block text-xs font-medium text-zinc-400"
            >
              {isAr ? 'إصدار ifl-patcher.jar (latest أو مثل v4.7.0)' : 'ifl-patcher.jar release tag'}
            </label>
            <input
              id="patcher-tag-input"
              type="text"
              dir="ltr"
              value={patcherTag}
              onChange={(e) => setPatcherTag(e.target.value)}
              placeholder="latest"
              className="w-full rounded-xl border border-white/10 bg-[#0B0B0F] px-3.5 py-2.5 text-sm text-white outline-none focus:border-[#0A84FF]"
            />
          </div>

          <button
            type="button"
            disabled={submitting || !status?.ready}
            onClick={startJob}
            className="inline-flex w-full items-center justify-center gap-2 rounded-xl bg-[#0A84FF] px-5 py-2.5 text-sm font-bold text-white transition-opacity hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-45 sm:w-auto"
          >
            {submitting ? (
              <>
                <Loader2 className="h-4 w-4 animate-spin" />
                {sourceMode === 'upload'
                  ? isAr
                    ? `جارٍ الرفع ${uploadPct}%`
                    : `Uploading ${uploadPct}%`
                  : isAr
                    ? 'جارٍ الإرسال...'
                    : 'Dispatching...'}
              </>
            ) : (
              <>
                <Play className="h-4 w-4" />
                {isAr ? 'تشغيل Patcher الآن' : 'Run Patcher Now'}
              </>
            )}
          </button>
        </div>

        {error && (
          <div className="rounded-xl border border-red-500/40 bg-red-950/40 p-3.5 text-xs text-red-200">
            <div className="flex items-center gap-2 font-bold text-red-300">
              <AlertCircle className="h-4 w-4 shrink-0" />
              {isAr ? 'تعذّر بدء أو إكمال المهمة' : 'Job error'}
            </div>
            <pre
              className="mt-2 max-h-48 overflow-auto whitespace-pre-wrap break-words rounded-lg bg-black/40 p-2.5 text-[11px] text-red-100"
              dir="ltr"
            >
              {error}
            </pre>
          </div>
        )}
      </div>

      {/* Active Job Progress & Verified Downloads */}
      {activeJob && (
        <div className="space-y-4 rounded-2xl border border-white/10 bg-[#141418] p-5 sm:p-6">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap items-center gap-2">
              <h2 className="text-base font-bold text-white" dir="ltr">
                Job {activeJob.jobId.slice(0, 8)}
              </h2>
              {statusBadge(activeJob.status, activeJob.verified)}
              {activeJob.patcherResolvedVersion && (
                <span
                  className="rounded-full bg-white/10 px-2.5 py-0.5 text-[11px] font-medium text-zinc-200"
                  dir="ltr"
                >
                  {activeJob.patcherResolvedVersion}
                </span>
              )}
            </div>

            <div className="flex items-center gap-2">
              {isSafeExternalUrl(activeJob.runUrl) && (
                <a
                  href={activeJob.runUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="inline-flex items-center gap-1 rounded-lg border border-white/10 bg-[#202026] px-2.5 py-1.5 text-[11px] font-semibold text-zinc-200 hover:bg-[#2a2a32]"
                >
                  <ExternalLink className="h-3 w-3" />
                  {isAr ? 'عرض السجل' : 'Run Log'}
                </a>
              )}
              {isRunning && (
                <button
                  type="button"
                  onClick={() => void cancelActiveJob()}
                  className="inline-flex items-center gap-1 rounded-lg border border-red-500/40 bg-red-950/40 px-2.5 py-1.5 text-[11px] font-semibold text-red-200 hover:bg-red-900/50"
                >
                  <XCircle className="h-3 w-3" />
                  {isAr ? 'إلغاء' : 'Cancel'}
                </button>
              )}
            </div>
          </div>

          {activeJob.error && (
            <div className="rounded-xl border border-red-500/35 bg-red-950/35 p-3 text-xs text-red-200" dir="ltr">
              {activeJob.error}
            </div>
          )}

          {/* Real workflow steps */}
          {activeJob.steps.length > 0 && (
            <div className="rounded-xl border border-white/10 bg-[#0B0B0F] p-3.5">
              <div className="mb-2 text-xs font-semibold text-zinc-300">
                {isAr ? 'خطوات التنفيذ الفعلية:' : 'Workflow steps:'}
              </div>
              <ul className="space-y-1.5">
                {activeJob.steps.map((step, idx) => (
                  <li key={`${step.name}-${idx}`} className="flex items-center gap-2 text-xs">
                    {step.status === 'completed' ? (
                      <CheckCircle2 className="h-3.5 w-3.5 shrink-0 text-[#30D158]" />
                    ) : step.status === 'in_progress' ? (
                      <Loader2 className="h-3.5 w-3.5 shrink-0 animate-spin text-[#58A6FF]" />
                    ) : step.status === 'failed' ? (
                      <AlertCircle className="h-3.5 w-3.5 shrink-0 text-red-400" />
                    ) : (
                      <Clock className="h-3.5 w-3.5 shrink-0 text-zinc-500" />
                    )}
                    <span
                      dir="ltr"
                      className={
                        step.status === 'skipped'
                          ? 'text-zinc-500 line-through'
                          : step.status === 'failed'
                            ? 'font-semibold text-red-300'
                            : 'text-zinc-200'
                      }
                    >
                      {step.name}
                    </span>
                  </li>
                ))}
              </ul>
            </div>
          )}

          {/* Verified Outputs */}
          {activeJob.verified && activeJob.files.length > 0 && (
            <div className="space-y-3">
              <div className="grid gap-2.5 sm:grid-cols-2">
                {isSafeDownloadUrl(activeJob.bundleUrl) && (
                  <button
                    type="button"
                    disabled={downloadingFile !== null}
                    onClick={() => void downloadArtifact(activeJob.bundleUrl!, 'safsata_csrc_bundle.zip')}
                    className="flex items-center justify-center gap-2 rounded-xl bg-[#30D158] px-4 py-3 text-sm font-bold text-black transition-opacity hover:opacity-90 disabled:opacity-60"
                  >
                    {downloadingFile === 'safsata_csrc_bundle.zip' ? (
                      <Loader2 className="h-4 w-4 animate-spin" />
                    ) : (
                      <Package className="h-4 w-4" />
                    )}
                    {isAr
                      ? `تنزيل حزمة csrc (${fmtSize(activeJob.bundleSizeBytes || 0)})`
                      : `Download csrc Bundle (${fmtSize(activeJob.bundleSizeBytes || 0)})`}
                  </button>
                )}

                {isSafeDownloadUrl(activeJob.apkUrl) && (
                  <button
                    type="button"
                    disabled={downloadingFile !== null}
                    onClick={() => void downloadArtifact(activeJob.apkUrl!, 'safsata_payload.apk')}
                    className="flex items-center justify-center gap-2 rounded-xl border border-[#0A84FF]/50 bg-[#0A84FF]/15 px-4 py-3 text-sm font-bold text-white transition-colors hover:bg-[#0A84FF]/25 disabled:opacity-60"
                  >
                    {downloadingFile === 'safsata_payload.apk' ? (
                      <Loader2 className="h-4 w-4 animate-spin" />
                    ) : (
                      <Download className="h-4 w-4" />
                    )}
                    {isAr
                      ? `تنزيل APK (${fmtSize(activeJob.apkArtifactSizeBytes || 0)})`
                      : `Download APK (${fmtSize(activeJob.apkArtifactSizeBytes || 0)})`}
                  </button>
                )}
              </div>

              <div className="space-y-2">
                {activeJob.files.map((f) => {
                  const Icon = f.name.endsWith('.xml') ? FileCode2 : FileArchive;
                  return (
                    <div
                      key={f.name}
                      className="flex flex-col gap-3 rounded-xl border border-white/10 bg-[#0B0B0F] p-3.5 sm:flex-row sm:items-center sm:justify-between"
                    >
                      <div className="flex min-w-0 items-start gap-3">
                        <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-[#0A84FF]/15 text-[#58A6FF]">
                          <Icon className="h-5 w-5" />
                        </div>
                        <div className="min-w-0">
                          <div className="flex flex-wrap items-center gap-2">
                            <span className="text-sm font-bold text-white" dir="ltr">
                              {f.name}
                            </span>
                            <span className="text-xs font-semibold text-[#30D158]" dir="ltr">
                              {fmtSize(f.sizeBytes)}
                            </span>
                          </div>
                          <div className="mt-0.5 text-[11px] text-zinc-400" dir="ltr">
                            {f.details}
                          </div>
                          <div
                            className="mt-0.5 truncate font-mono text-[10px] text-zinc-500"
                            dir="ltr"
                          >
                            SHA-256: {f.sha256}
                          </div>
                        </div>
                      </div>
                      {isSafeDownloadUrl(f.downloadUrl) && (
                        <button
                          type="button"
                          disabled={downloadingFile !== null}
                          onClick={() => void downloadArtifact(f.downloadUrl, f.name)}
                          className="inline-flex shrink-0 items-center justify-center gap-1.5 rounded-xl bg-[#0A84FF] px-4 py-2 text-xs font-bold text-white transition-opacity hover:opacity-90 disabled:opacity-60"
                        >
                          {downloadingFile === f.name ? (
                            <Loader2 className="h-3.5 w-3.5 animate-spin" />
                          ) : (
                            <Download className="h-3.5 w-3.5" />
                          )}
                          {isAr ? 'تنزيل' : 'Download'}
                        </button>
                      )}
                    </div>
                  );
                })}
              </div>

              {activeJob.markerChecks.length > 0 && (
                <div className="rounded-xl border border-white/10 bg-[#0B0B0F] p-3.5">
                  <div className="mb-2 text-xs font-semibold text-zinc-300">
                    {isAr ? 'التحقق من ملفات SAFSATA داخل ifl_sources.zip:' : 'SAFSATA marker checks:'}
                  </div>
                  <div className="flex flex-wrap gap-2" dir="ltr">
                    {activeJob.markerChecks.map((m) => (
                      <span
                        key={m.name}
                        className={`rounded-full px-2.5 py-1 text-[11px] font-semibold ${
                          m.found
                            ? 'bg-[#30D158]/15 text-[#30D158]'
                            : 'bg-amber-500/15 text-amber-300'
                        }`}
                      >
                        {m.found ? '✓' : '✗'} {m.name}
                      </span>
                    ))}
                  </div>
                </div>
              )}

              {(activeJob.patcherLog || isSafeDownloadUrl(activeJob.logUrl)) && (
                <details className="rounded-xl border border-white/10 bg-[#0B0B0F] p-3">
                  <summary className="flex cursor-pointer items-center justify-between text-xs font-semibold text-zinc-300">
                    <span>{isAr ? 'عرض سجل تشغيل ifl-patcher' : 'Show patcher output log'}</span>
                    {isSafeDownloadUrl(activeJob.logUrl) && (
                      <button
                        type="button"
                        disabled={downloadingFile !== null}
                        onClick={(e) => {
                          e.stopPropagation();
                          void downloadArtifact(activeJob.logUrl!, 'patcher.log');
                        }}
                        className="inline-flex items-center gap-1 text-[11px] font-semibold text-[#58A6FF] hover:underline disabled:opacity-60"
                      >
                        {downloadingFile === 'patcher.log' ? (
                          <Loader2 className="h-3 w-3 animate-spin" />
                        ) : (
                          <FileText className="h-3 w-3" />
                        )}
                        patcher.log
                      </button>
                    )}
                  </summary>
                  {activeJob.patcherLog && (
                    <pre
                      className="mt-2 max-h-48 overflow-auto whitespace-pre-wrap break-words text-[11px] text-zinc-300"
                      dir="ltr"
                    >
                      {activeJob.patcherLog}
                    </pre>
                  )}
                </details>
              )}
            </div>
          )}
        </div>
      )}

      {/* Recent Jobs History */}
      {recentJobs.length > 0 && (
        <div className="rounded-2xl border border-white/10 bg-[#141418] p-5">
          <h3 className="mb-3 text-sm font-bold text-white">
            {isAr ? 'سجل المهام السابقة' : 'Recent Jobs'}
          </h3>
          <div className="space-y-2">
            {recentJobs.slice(0, 8).map((j) => (
              <button
                key={j.jobId}
                type="button"
                onClick={() => setActiveJob(j)}
                className={`flex w-full items-center justify-between gap-3 rounded-xl border px-3.5 py-2.5 text-start transition-colors ${
                  activeJob?.jobId === j.jobId
                    ? 'border-[#0A84FF]/60 bg-[#0A84FF]/10'
                    : 'border-white/10 bg-[#0B0B0F] hover:border-white/20'
                }`}
              >
                <div className="min-w-0">
                  <div className="flex flex-wrap items-center gap-2 text-xs font-semibold text-white" dir="ltr">
                    <span>{j.jobId.slice(0, 8)}</span>
                    <span className="text-[11px] font-normal text-zinc-400">{j.sourceMode}</span>
                  </div>
                  <div className="mt-0.5 text-[11px] text-zinc-500" dir="ltr">
                    {new Date(j.createdAt).toLocaleString()}
                  </div>
                </div>
                {statusBadge(j.status, j.verified)}
              </button>
            ))}
          </div>
        </div>
      )}
    </section>
  );
}
