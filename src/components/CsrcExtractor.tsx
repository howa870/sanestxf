import {
  AlertCircle,
  CheckCircle2,
  Download,
  FileArchive,
  FileCode2,
  Loader2,
  Package,
  RefreshCw,
  Upload,
} from 'lucide-react';
import { useCallback, useEffect, useRef, useState } from 'react';
import type { PreviewLang } from '../data/safsataData';

interface ExtractedFileMeta {
  name: string;
  sizeBytes: number;
  sha256: string;
  valid: boolean;
  details: string;
  downloadUrl: string;
}

interface CsrcJobResult {
  jobId: string;
  createdAt: string;
  uploadedName: string;
  apkName: string;
  apkSizeBytes: number;
  files: ExtractedFileMeta[];
  bundleUrl: string;
  bundleSizeBytes: number;
  patcherLog: string;
  markerChecks: { name: string; found: boolean }[];
}

interface CsrcStatus {
  ready: boolean;
  java: { ok: boolean; version: string };
  patcher: { exists: boolean; version: string; sizeBytes: number };
  latestJob: CsrcJobResult | null;
}

function fmtSize(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

export function CsrcExtractor({ lang }: { lang: PreviewLang }) {
  const isAr = lang === 'ar';
  const inputRef = useRef<HTMLInputElement>(null);

  const [status, setStatus] = useState<CsrcStatus | null>(null);
  const [statusErr, setStatusErr] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);
  const [progress, setProgress] = useState(0);
  const [phase, setPhase] = useState<'idle' | 'upload' | 'extract'>('idle');
  const [error, setError] = useState<string | null>(null);
  const [result, setResult] = useState<CsrcJobResult | null>(null);
  const [selectedName, setSelectedName] = useState<string | null>(null);

  const loadStatus = useCallback(async () => {
    setStatusErr(null);
    try {
      const resp = await fetch('/api/csrc/status');
      if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
      const data = (await resp.json()) as CsrcStatus;
      setStatus(data);
      if (data.latestJob) {
        setResult((prev) => prev ?? data.latestJob);
      }
    } catch (err) {
      setStatusErr(err instanceof Error ? err.message : String(err));
    }
  }, []);

  useEffect(() => {
    void loadStatus();
  }, [loadStatus]);

  const handleFile = (file: File | null | undefined) => {
    if (!file) return;
    const lower = file.name.toLowerCase();
    if (!lower.endsWith('.zip') && !lower.endsWith('.apk')) {
      setError(
        isAr
          ? 'اختر ملف ZIP (مثل SAFSATA-Patcher-Payload.zip) أو ملف APK مباشرة.'
          : 'Please choose a .zip or .apk file.',
      );
      return;
    }

    setError(null);
    setSelectedName(file.name);
    setUploading(true);
    setProgress(0);
    setPhase('upload');

    const formData = new FormData();
    formData.append('payload', file);

    const xhr = new XMLHttpRequest();
    xhr.open('POST', '/api/csrc/extract', true);

    xhr.upload.onprogress = (ev) => {
      if (ev.lengthComputable) {
        const pct = Math.round((ev.loaded / ev.total) * 100);
        setProgress(pct);
        if (pct >= 100) setPhase('extract');
      }
    };

    xhr.onload = () => {
      setUploading(false);
      setPhase('idle');
      try {
        const parsed = JSON.parse(xhr.responseText) as {
          ok: boolean;
          result?: CsrcJobResult;
          error?: string;
        };
        if (xhr.status >= 200 && xhr.status < 300 && parsed.ok && parsed.result) {
          setResult(parsed.result);
          setError(null);
        } else {
          setError(parsed.error || `HTTP ${xhr.status}`);
        }
      } catch {
        setError(`HTTP ${xhr.status}: ${xhr.responseText.slice(0, 300)}`);
      }
    };

    xhr.onerror = () => {
      setUploading(false);
      setPhase('idle');
      setError(isAr ? 'تعذّر الاتصال بالخادم أثناء رفع الملف.' : 'Network error while uploading.');
    };

    xhr.send(formData);
  };

  return (
    <section
      dir={isAr ? 'rtl' : 'ltr'}
      className="mx-auto max-w-3xl space-y-5"
      aria-label={isAr ? 'مستخرج ملفات csrc من الهاتف' : 'Mobile csrc Extractor'}
    >
      {/* Header card */}
      <div className="rounded-2xl border border-white/10 bg-[#141418] p-5 sm:p-6">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h1 className="text-xl font-bold text-white sm:text-2xl">
              {isAr ? 'استخراج ملفات csrc من الهاتف' : 'Mobile csrc Extractor'}
            </h1>
            <p className="mt-1.5 text-sm leading-relaxed text-zinc-400">
              {isAr
                ? 'ارفع ملف SAFSATA-Patcher-Payload (8).zip من هاتفك مباشرة، وسيقوم الخادم باستخراج APK وتشغيل ifl-patcher.jar (v4.7.0) عبر Java 21 ثم توفير روابط تنزيل مباشرة للملفات الثلاثة.'
                : 'Upload SAFSATA-Patcher-Payload.zip directly from your phone to extract the APK, run ifl-patcher.jar v4.7.0 via Java 21, and download the 3 generated csrc files.'}
            </p>
          </div>
          <button
            type="button"
            onClick={() => void loadStatus()}
            className="inline-flex items-center gap-1.5 rounded-xl border border-white/10 bg-[#202026] px-3 py-2 text-xs font-semibold text-zinc-200 transition-colors hover:bg-[#2a2a32]"
          >
            <RefreshCw className="h-3.5 w-3.5" />
            {isAr ? 'تحديث الحالة' : 'Refresh'}
          </button>
        </div>

        {/* Real backend status indicators */}
        <div className="mt-4 grid gap-2.5 sm:grid-cols-2">
          <div className="flex items-center gap-2.5 rounded-xl border border-white/10 bg-[#0B0B0F] px-3.5 py-2.5">
            {status?.java.ok ? (
              <CheckCircle2 className="h-4 w-4 shrink-0 text-[#30D158]" />
            ) : (
              <AlertCircle className="h-4 w-4 shrink-0 text-amber-400" />
            )}
            <div className="min-w-0">
              <div className="text-xs font-semibold text-white">Java 21</div>
              <div className="truncate text-[11px] text-zinc-400" dir="ltr">
                {statusErr
                  ? statusErr
                  : status
                    ? status.java.version
                    : isAr
                      ? 'جارٍ الفحص...'
                      : 'Checking...'}
              </div>
            </div>
          </div>

          <div className="flex items-center gap-2.5 rounded-xl border border-white/10 bg-[#0B0B0F] px-3.5 py-2.5">
            {status?.patcher.exists ? (
              <CheckCircle2 className="h-4 w-4 shrink-0 text-[#30D158]" />
            ) : (
              <AlertCircle className="h-4 w-4 shrink-0 text-amber-400" />
            )}
            <div className="min-w-0">
              <div className="text-xs font-semibold text-white">ifl-patcher.jar v4.7.0</div>
              <div className="truncate text-[11px] text-zinc-400" dir="ltr">
                {status
                  ? status.patcher.exists
                    ? fmtSize(status.patcher.sizeBytes)
                    : 'Missing'
                  : isAr
                    ? 'جارٍ الفحص...'
                    : 'Checking...'}
              </div>
            </div>
          </div>
        </div>
      </div>

      {/* Upload Box */}
      <div className="rounded-2xl border border-dashed border-[#0A84FF]/50 bg-[#0E1624] p-6 text-center">
        <input
          ref={inputRef}
          type="file"
          accept=".zip,.apk,application/zip,application/vnd.android.package-archive"
          className="hidden"
          onChange={(e) => {
            handleFile(e.target.files?.[0]);
            e.target.value = '';
          }}
        />

        <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-2xl bg-[#0A84FF]/20 text-[#58A6FF]">
          {uploading ? <Loader2 className="h-7 w-7 animate-spin" /> : <Upload className="h-7 w-7" />}
        </div>

        <h2 className="mt-3 text-base font-bold text-white">
          {uploading
            ? phase === 'upload'
              ? isAr
                ? `جارٍ رفع الملف... ${progress}%`
                : `Uploading... ${progress}%`
              : isAr
                ? 'جارٍ تشغيل csrc واستخراج الملفات...'
                : 'Running csrc & verifying outputs...'
            : isAr
              ? 'اختر ملف SAFSATA-Patcher-Payload (8).zip'
              : 'Choose SAFSATA-Patcher-Payload (8).zip'}
        </h2>
        <p className="mt-1 text-xs text-zinc-400">
          {selectedName
            ? selectedName
            : isAr
              ? 'يدعم ملفات .zip أو .apk حتى 80 MB من مدير الملفات في Android'
              : 'Supports .zip or .apk up to 80 MB from Android Files'}
        </p>

        {uploading && (
          <div className="mx-auto mt-4 h-2 w-full max-w-xs overflow-hidden rounded-full bg-white/10">
            <div
              className="h-full rounded-full bg-[#0A84FF] transition-all duration-150"
              style={{ width: `${phase === 'extract' ? 100 : progress}%` }}
            />
          </div>
        )}

        <button
          type="button"
          disabled={uploading}
          onClick={() => inputRef.current?.click()}
          className="mt-4 inline-flex w-full max-w-xs items-center justify-center gap-2 rounded-xl bg-[#0A84FF] px-5 py-3 text-sm font-bold text-white transition-opacity hover:opacity-90 disabled:opacity-50"
        >
          <Upload className="h-4 w-4" />
          {isAr ? 'اختيار الملف وبدء الاستخراج' : 'Select File & Extract'}
        </button>
      </div>

      {/* Real error display */}
      {error && (
        <div className="rounded-2xl border border-red-500/40 bg-red-950/40 p-4 text-sm text-red-200">
          <div className="flex items-center gap-2 font-bold text-red-300">
            <AlertCircle className="h-4 w-4 shrink-0" />
            {isAr ? 'حدث خطأ أثناء الاستخراج' : 'Extraction failed'}
          </div>
          <pre className="mt-2 max-h-56 overflow-auto whitespace-pre-wrap break-words rounded-xl bg-black/40 p-3 text-xs text-red-100" dir="ltr">
            {error}
          </pre>
        </div>
      )}

      {/* Real extracted outputs + direct phone downloads */}
      {result && (
        <div className="space-y-4 rounded-2xl border border-[#30D158]/35 bg-[#141418] p-5">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex items-center gap-2">
              <CheckCircle2 className="h-5 w-5 text-[#30D158]" />
              <h2 className="text-base font-bold text-white">
                {isAr ? 'تم الاستخراج والتحقق بنجاح' : 'Extracted & Verified'}
              </h2>
            </div>
            <span className="rounded-full bg-[#30D158]/15 px-3 py-1 text-[11px] font-semibold text-[#30D158]" dir="ltr">
              {result.apkName} ({fmtSize(result.apkSizeBytes)})
            </span>
          </div>

          {/* One-tap combined bundle download */}
          <a
            href={result.bundleUrl}
            download="safsata_csrc_bundle.zip"
            className="flex w-full items-center justify-center gap-2 rounded-xl bg-[#30D158] px-4 py-3 text-sm font-bold text-black transition-opacity hover:opacity-90"
          >
            <Package className="h-4 w-4" />
            {isAr
              ? `تحميل الملفات الثلاثة معاً (${fmtSize(result.bundleSizeBytes)})`
              : `Download All 3 Files (${fmtSize(result.bundleSizeBytes)})`}
          </a>

          {/* Individual files */}
          <div className="space-y-2.5">
            {result.files.map((f) => {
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
                      <div className="mt-0.5 truncate font-mono text-[10px] text-zinc-500" dir="ltr">
                        SHA-256: {f.sha256}
                      </div>
                    </div>
                  </div>
                  <a
                    href={f.downloadUrl}
                    download={f.name}
                    className="inline-flex shrink-0 items-center justify-center gap-1.5 rounded-xl bg-[#0A84FF] px-4 py-2 text-xs font-bold text-white transition-opacity hover:opacity-90"
                  >
                    <Download className="h-3.5 w-3.5" />
                    {isAr ? 'تنزيل' : 'Download'}
                  </a>
                </div>
              );
            })}
          </div>

          {/* Class marker checks in ifl_sources.zip */}
          {result.markerChecks.length > 0 && (
            <div className="rounded-xl border border-white/10 bg-[#0B0B0F] p-3.5">
              <div className="mb-2 text-xs font-semibold text-zinc-300">
                {isAr ? 'فحص وجود ملفات SAFSATA داخل ifl_sources.zip:' : 'SAFSATA marker checks:'}
              </div>
              <div className="flex flex-wrap gap-2" dir="ltr">
                {result.markerChecks.map((m) => (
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

          {result.patcherLog && (
            <details className="rounded-xl border border-white/10 bg-[#0B0B0F] p-3">
              <summary className="cursor-pointer text-xs font-semibold text-zinc-400">
                {isAr ? 'عرض سجل تشغيل ifl-patcher' : 'Show patcher output log'}
              </summary>
              <pre
                className="mt-2 max-h-48 overflow-auto whitespace-pre-wrap break-words text-[11px] text-zinc-300"
                dir="ltr"
              >
                {result.patcherLog}
              </pre>
            </details>
          )}
        </div>
      )}
    </section>
  );
}
