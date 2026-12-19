import { ExternalLink, FolderGit2, ShieldCheck } from 'lucide-react';

const SUMMARY = [
  { label: 'عدد الملفات', value: '352' },
  { label: 'أخطاء المراجع', value: '0' },
  { label: 'المستودع المعتمد', value: 'sanestxf' },
];

const FOLDERS = [
  { path: 'SAFSATA/app/src/main/java/venista/app/', note: '191 ملف Java' },
  { path: 'SAFSATA/app/src/main/res/', note: 'الموارد (EN + AR فقط)' },
  { path: 'SAFSATA/gradle/ + gradlew + *.gradle.kts', note: 'هيكل Gradle مستقل' },
  { path: 'SAFSATA/.github/workflows/build_safsata_apk.yml', note: 'قالب CI للبناء' },
  { path: 'SAFSATA/docs/', note: 'PATCHER_CONTRACT, INTEGRATION_MAP, MERGE_GUIDE' },
];

export default function App() {
  return (
    <main className="min-h-screen bg-[#09090d] text-white flex items-center justify-center px-5 py-10">
      <div className="w-full max-w-lg rounded-3xl border border-purple-500/25 bg-[#12121a] p-7 shadow-[0_0_50px_rgba(168,85,247,0.12)]">
        <div className="flex items-center gap-3 mb-5">
          <div className="h-12 w-12 rounded-2xl bg-gradient-to-br from-purple-600 via-fuchsia-500 to-pink-500 flex items-center justify-center shadow-[0_0_24px_rgba(219,39,119,0.35)]">
            <FolderGit2 className="h-6 w-6 text-white" />
          </div>
          <div>
            <h1 className="text-2xl font-bold tracking-wide">SAFSATA</h1>
            <p className="text-xs text-zinc-400">المصدر الوحيد المعتمد للمزامنة مع GitHub</p>
          </div>
        </div>

        <p className="text-sm text-zinc-300 leading-relaxed mb-6">
          تم حذف النسخة المكررة <span className="font-mono text-zinc-200" dir="ltr">SAFSATA.zip</span> وبقي مجلد{' '}
          <span className="font-mono text-zinc-200" dir="ltr">SAFSATA/</span> مرتبطاً بمستودع{' '}
          <span className="font-mono text-pink-300" dir="ltr">
            github.com/howa870/sanestxf
          </span>{' '}
          فقط.
        </p>

        <div className="grid grid-cols-3 gap-3 mb-6">
          {SUMMARY.map((item) => (
            <div
              key={item.label}
              className="rounded-2xl border border-white/10 bg-[#0b0b11] px-3 py-3 text-center"
            >
              <div className="text-lg font-bold text-white">{item.value}</div>
              <div className="text-[11px] text-zinc-400 mt-0.5">{item.label}</div>
            </div>
          ))}
        </div>

        <a
          href="https://github.com/howa870/sanestxf/tree/main/SAFSATA"
          target="_blank"
          rel="noopener noreferrer"
          className="w-full inline-flex items-center justify-center gap-2.5 rounded-2xl bg-gradient-to-l from-purple-600 via-fuchsia-600 to-pink-500 px-5 py-3.5 text-sm font-semibold text-white shadow-[0_0_24px_rgba(168,85,247,0.3)] hover:opacity-95 active:scale-[0.99] transition"
        >
          <ExternalLink className="h-4 w-4" />
          فتح مجلد SAFSATA على GitHub
        </a>

        <div className="mt-6 pt-5 border-t border-white/10 space-y-2.5">
          <div className="flex items-center gap-2 text-xs font-medium text-emerald-400 mb-2">
            <ShieldCheck className="h-4 w-4" />
            محتويات المجلد المتزامن مع المستودع
          </div>
          {FOLDERS.map((f) => (
            <div
              key={f.path}
              className="flex items-center justify-between gap-3 rounded-xl bg-[#0b0b11] px-3.5 py-2.5 text-xs"
            >
              <span className="font-mono text-zinc-200 truncate" dir="ltr">
                {f.path}
              </span>
              <span className="text-zinc-400 shrink-0">{f.note}</span>
            </div>
          ))}
        </div>
      </div>
    </main>
  );
}
