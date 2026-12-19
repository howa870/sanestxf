import { Check, Copy } from 'lucide-react';
import { useState } from 'react';
import { COLOR_TOKENS, type PreviewLang, type PreviewTheme } from '../data/safsataData';

interface PaletteInspectorProps {
  theme: PreviewTheme;
  lang: PreviewLang;
}

export function PaletteInspector({ theme, lang }: PaletteInspectorProps) {
  const [copied, setCopied] = useState<string | null>(null);

  const handleCopy = (hex: string) => {
    try {
      navigator.clipboard?.writeText(hex);
    } catch {
      // Ignore clipboard failures in restricted iframes
    }
    setCopied(hex);
    window.setTimeout(() => setCopied((prev) => (prev === hex ? null : prev)), 1200);
  };

  return (
    <section
      aria-label={lang === 'ar' ? 'ألوان النظام' : 'Color tokens'}
      className="rounded-2xl border border-white/10 bg-[#141418] p-5"
    >
      <div className="mb-3 flex items-baseline justify-between gap-2">
        <h2 className="text-sm font-semibold text-white">
          {lang === 'ar' ? 'رموز الألوان من colors.xml' : 'Color Tokens from colors.xml'}
        </h2>
        <span className="text-xs text-zinc-400">
          {theme === 'dark' ? (lang === 'ar' ? 'الداكن' : 'Dark') : (lang === 'ar' ? 'الفاتح' : 'Light')}
        </span>
      </div>

      <div className="grid gap-1 sm:grid-cols-2 sm:gap-x-4">
        {COLOR_TOKENS.map((tok) => {
          const hex = theme === 'dark' ? tok.dark : tok.light;
          const isCopied = copied === hex;
          return (
            <button
              key={tok.name}
              type="button"
              onClick={() => handleCopy(hex)}
              className="flex w-full items-center justify-between gap-2.5 rounded-xl px-2 py-2 text-start transition-colors hover:bg-white/[0.04] focus-visible:outline-2 focus-visible:outline-[#0A84FF]"
            >
              <div className="flex min-w-0 items-center gap-2.5">
                <span
                  className="h-6 w-6 shrink-0 rounded-lg border border-white/15"
                  style={{ backgroundColor: hex }}
                  aria-hidden="true"
                />
                <div className="min-w-0 text-start">
                  <div className="truncate text-xs font-medium text-zinc-100">{tok.label[lang]}</div>
                  <div className="truncate font-mono text-[10.5px] text-zinc-500">
                    <span dir="ltr">{tok.name}</span>
                  </div>
                </div>
              </div>
              <span className="flex shrink-0 items-center gap-1 font-mono text-[11px] tabular-nums text-zinc-300" dir="ltr">
                {hex}
                {isCopied ? (
                  <Check className="h-3 w-3 text-[#30D158]" />
                ) : (
                  <Copy className="h-3 w-3 text-zinc-500" />
                )}
              </span>
            </button>
          );
        })}
      </div>
    </section>
  );
}
