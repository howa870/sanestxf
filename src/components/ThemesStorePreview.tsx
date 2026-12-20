import {
  Check,
  ChevronLeft,
  ChevronRight,
  Heart,
  Home,
  MessageCircle,
  Palette,
  PlusSquare,
  Search,
  Send,
  User,
  X,
} from 'lucide-react';
import { useMemo, useState } from 'react';
import type { PreviewLang } from '../data/safsataData';
import {
  INSTAGRAM_THEMES,
  type SafsataThemeSpec,
  type ThemeCategory,
} from '../data/safsataThemes';

interface ThemesStorePreviewProps {
  lang: PreviewLang;
  activeTheme: SafsataThemeSpec;
  onSelectTheme: (theme: SafsataThemeSpec) => void;
  onBack: () => void;
}

const CAT_LABELS: Record<ThemeCategory, { ar: string; en: string }> = {
  all: { ar: 'الكل', en: 'All' },
  dark: { ar: 'داكنة', en: 'Dark' },
  colorful: { ar: 'ملوّنة', en: 'Colorful' },
  vibrant: { ar: 'جريئة', en: 'Vibrant' },
  minimal: { ar: 'هادئة', en: 'Minimal' },
};

// Fixed SAFSATA UI palette — NEVER changes when picking an Instagram theme!
const SAF = {
  bg: '#000000',
  card: '#141418',
  surface: '#202026',
  stroke: 'rgba(255,255,255,0.12)',
  text: '#FFFFFF',
  sub: '#98989F',
  accent: '#0A84FF',
  green: '#30D158',
};

function isBrightHex(hex: string): boolean {
  const c = hex.replace('#', '');
  if (c.length !== 6) return false;
  const r = parseInt(c.slice(0, 2), 16);
  const g = parseInt(c.slice(2, 4), 16);
  const b = parseInt(c.slice(4, 6), 16);
  return (r * 299 + g * 587 + b * 114) / 1000 >= 185;
}

export function ThemesStorePreview({
  lang,
  activeTheme,
  onSelectTheme,
  onBack,
}: ThemesStorePreviewProps) {
  const isAr = lang === 'ar';
  const BackIcon = isAr ? ChevronRight : ChevronLeft;
  const [query, setQuery] = useState('');
  const [category, setCategory] = useState<ThemeCategory>('all');
  const [igMode, setIgMode] = useState<'dark' | 'light' | 'system'>('dark');

  const categories: ThemeCategory[] = ['all', 'dark', 'colorful', 'vibrant', 'minimal'];

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return INSTAGRAM_THEMES.filter((t) => {
      const catOk = category === 'all' || t.category === category;
      const textOk =
        !q ||
        t.nameAr.toLowerCase().includes(q) ||
        t.nameEn.toLowerCase().includes(q) ||
        t.id.toLowerCase().includes(q);
      return catOk && textOk;
    });
  }, [query, category]);

  return (
    <div className="space-y-3 pt-1 pb-3">
      {/* Top Bar (Fixed SAFSATA style) */}
      <div className="flex items-center justify-between">
        <button
          type="button"
          onClick={onBack}
          aria-label={isAr ? 'رجوع' : 'Back'}
          className="tap-scale flex h-[34px] w-[34px] items-center justify-center rounded-full"
          style={{
            backgroundColor: SAF.surface,
            border: `0.7px solid ${SAF.stroke}`,
            color: SAF.text,
          }}
        >
          <BackIcon size={18} strokeWidth={2.2} />
        </button>
        <div
          className="rounded-full px-3 py-1 text-[11px] font-semibold"
          style={{
            backgroundColor: SAF.surface,
            border: `0.7px solid ${SAF.stroke}`,
            color: SAF.text,
          }}
        >
          {INSTAGRAM_THEMES.length - 1} {isAr ? 'سمة لـ Instagram' : 'IG Themes'}
        </div>
      </div>

      {/* Hero (Fixed SAFSATA style) */}
      <div
        className="rounded-[22px] p-4 text-white"
        style={{
          background: 'linear-gradient(135deg, #1A1432 0%, #0E2954 55%, #1E1B4B 100%)',
          border: '0.8px solid rgba(255,255,255,0.16)',
        }}
      >
        <div className="flex items-center gap-3">
          <div className="flex h-[44px] w-[44px] shrink-0 items-center justify-center rounded-[14px] bg-white/15">
            <Palette size={22} className="text-white" />
          </div>
          <div className="min-w-0 flex-1">
            <div className="text-[18px] font-bold leading-tight">
              {isAr ? 'متجر سمات Instagram' : 'Instagram Themes'}
            </div>
            <div className="mt-0.5 text-[11px] leading-snug text-white/80">
              {isAr
                ? 'تُطبّق السمات مباشرة على واجهة Instagram — واجهة SAFSATA تبقى ثابتة.'
                : 'Applied live to Instagram UI — SAFSATA keeps its fixed palette.'}
            </div>
          </div>
        </div>
      </div>

      {/* Live Preview of how the selected theme looks INSIDE Instagram */}
      <div
        className="overflow-hidden rounded-[20px] p-3 transition-colors duration-200"
        style={{
          backgroundColor: activeTheme.bg,
          border: `1px solid ${activeTheme.stroke}`,
        }}
      >
        <div className="mb-2 flex items-center justify-between text-[10.5px]">
          <span className="font-semibold" style={{ color: activeTheme.sub }}>
            {isAr ? 'معاينة داخل تطبيق Instagram:' : 'Live inside Instagram:'}
          </span>
          <span
            className="rounded-full px-2 py-0.5 font-semibold"
            style={{
              backgroundColor: activeTheme.isDefault ? 'rgba(255,255,255,0.12)' : `${activeTheme.accent}28`,
              color: activeTheme.isDefault ? activeTheme.text : activeTheme.accent,
            }}
          >
            {isAr ? activeTheme.nameAr : activeTheme.nameEn}
          </span>
        </div>

        {/* Mini Instagram Chrome */}
        <div
          className="rounded-[14px] p-2.5"
          style={{ backgroundColor: activeTheme.card, border: `0.7px solid ${activeTheme.stroke}` }}
        >
          <div className="flex items-center justify-between" dir="ltr">
            <span className="text-[13px] font-bold tracking-tight" style={{ color: activeTheme.text }}>
              Instagram
            </span>
            <div className="flex items-center gap-2.5">
              <Heart size={14} style={{ color: activeTheme.text }} />
              <MessageCircle size={14} style={{ color: activeTheme.accent }} />
            </div>
          </div>

          {/* Stories */}
          <div className="mt-2.5 flex items-center gap-2.5" dir="ltr">
            {['_eufx', 'safsata', 'design', 'news'].map((u, i) => (
              <div key={u} className="flex flex-col items-center gap-1">
                <div
                  className="h-[30px] w-[30px] rounded-full p-[2px]"
                  style={{
                    background:
                      i === 0
                        ? `linear-gradient(135deg, ${activeTheme.accent}, ${activeTheme.accent2})`
                        : activeTheme.stroke,
                  }}
                >
                  <div className="h-full w-full rounded-full" style={{ backgroundColor: activeTheme.surface }} />
                </div>
                <span className="text-[8.5px]" style={{ color: activeTheme.sub }}>
                  {u}
                </span>
              </div>
            ))}
          </div>

          {/* Bottom Tab Bar */}
          <div
            className="mt-2.5 flex items-center justify-around rounded-[10px] py-1.5"
            style={{ backgroundColor: activeTheme.surface }}
            dir="ltr"
          >
            <Home size={14} style={{ color: activeTheme.accent }} />
            <Search size={14} style={{ color: activeTheme.sub }} />
            <PlusSquare size={14} style={{ color: activeTheme.sub }} />
            <Send size={14} style={{ color: activeTheme.sub }} />
            <User size={14} style={{ color: activeTheme.sub }} />
          </div>
        </div>
      </div>

      {/* Instagram Base Night Mode Card (Fixed SAFSATA style) */}
      <div
        className="rounded-[18px] p-3"
        style={{ backgroundColor: SAF.card, border: `0.7px solid ${SAF.stroke}` }}
      >
        <div className="flex items-center justify-between">
          <span className="text-[13px] font-semibold" style={{ color: SAF.text }}>
            {isAr ? 'وضع Instagram الأساسي' : 'Instagram Base Mode'}
          </span>
          <span
            className="rounded-full px-2 py-0.5 text-[9.5px] font-semibold"
            style={{ backgroundColor: 'rgba(10,132,255,0.16)', color: '#93C5FD' }}
          >
            Android 12+
          </span>
        </div>
        <div
          className="mt-2 grid grid-cols-3 gap-1 rounded-[12px] p-1"
          style={{ backgroundColor: SAF.bg }}
        >
          {(['dark', 'light', 'system'] as const).map((m) => {
            const active = igMode === m;
            return (
              <button
                key={m}
                type="button"
                onClick={() => setIgMode(m)}
                className="rounded-[9px] py-1.5 text-[11px] font-semibold transition-colors"
                style={{
                  backgroundColor: active ? SAF.surface : 'transparent',
                  color: active ? SAF.text : SAF.sub,
                }}
              >
                {m === 'dark'
                  ? isAr
                    ? 'داكن'
                    : 'Dark'
                  : m === 'light'
                    ? isAr
                      ? 'فاتح'
                      : 'Light'
                    : isAr
                      ? 'النظام'
                      : 'System'}
              </button>
            );
          })}
        </div>
      </div>

      {/* Search */}
      <div
        className="flex items-center gap-2 rounded-[13px] px-3 py-2"
        style={{ backgroundColor: SAF.card, border: `0.7px solid ${SAF.stroke}` }}
      >
        <Search size={15} style={{ color: SAF.sub }} />
        <input
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder={isAr ? 'ابحث عن سمة (AMOLED، Galaxy، Neon...)' : 'Search themes...'}
          className="w-full bg-transparent text-[12.5px] outline-none placeholder:text-zinc-500"
          style={{ color: SAF.text }}
        />
        {query && (
          <button type="button" onClick={() => setQuery('')} aria-label="Clear">
            <X size={14} style={{ color: SAF.sub }} />
          </button>
        )}
      </div>

      {/* Categories */}
      <div className="flex gap-1.5 overflow-x-auto pb-0.5">
        {categories.map((cat) => {
          const sel = category === cat;
          const count =
            cat === 'all'
              ? INSTAGRAM_THEMES.length
              : INSTAGRAM_THEMES.filter((t) => t.category === cat).length;
          return (
            <button
              key={cat}
              type="button"
              onClick={() => setCategory(cat)}
              className="shrink-0 whitespace-nowrap rounded-full px-3 py-1.5 text-[11px] font-semibold transition-colors"
              style={{
                backgroundColor: sel ? SAF.accent : SAF.card,
                color: sel ? '#FFFFFF' : SAF.sub,
                border: `0.7px solid ${sel ? 'transparent' : SAF.stroke}`,
              }}
            >
              {isAr ? CAT_LABELS[cat].ar : CAT_LABELS[cat].en} ({count})
            </button>
          );
        })}
      </div>

      {/* Theme Cards */}
      <div className="space-y-2.5">
        {filtered.map((t) => {
          const applied = activeTheme.id === t.id;
          return (
            <div
              key={t.id}
              onClick={() => onSelectTheme(t)}
              role="button"
              tabIndex={0}
              onKeyDown={(e) => {
                if (e.key === 'Enter' || e.key === ' ') onSelectTheme(t);
              }}
              className="cursor-pointer rounded-[18px] p-3 transition-transform active:scale-[0.98]"
              style={{
                backgroundColor: SAF.card,
                border: `${applied ? 1.4 : 0.7}px solid ${applied ? SAF.green : SAF.stroke}`,
              }}
            >
              {/* Instagram mini swatch card */}
              <div
                className="rounded-[12px] p-2"
                style={{ backgroundColor: t.bg, border: `0.7px solid ${t.stroke}` }}
              >
                <div className="flex items-center justify-between" dir="ltr">
                  <span className="text-[9.5px] font-bold" style={{ color: t.text }}>
                    Instagram
                  </span>
                  <div className="flex items-center gap-1">
                    <span className="h-[6px] w-[6px] rounded-full" style={{ backgroundColor: t.sub }} />
                    <span className="h-[6px] w-[6px] rounded-full" style={{ backgroundColor: t.accent }} />
                  </div>
                </div>
                <div
                  className="mt-1.5 flex items-center gap-2 rounded-[8px] px-2 py-1.5"
                  style={{ backgroundColor: t.card }}
                >
                  <div
                    className="h-[18px] w-[18px] shrink-0 rounded-[5px]"
                    style={{
                      background: `linear-gradient(135deg, ${t.heroStart}, ${t.heroMid}, ${t.accent})`,
                    }}
                  />
                  <div className="flex-1 space-y-1">
                    <div className="h-[3.5px] w-14 rounded-full" style={{ backgroundColor: t.text, opacity: 0.8 }} />
                    <div className="h-[3px] w-9 rounded-full" style={{ backgroundColor: t.sub, opacity: 0.65 }} />
                  </div>
                  <div className="h-[7px] w-[18px] rounded-full" style={{ backgroundColor: t.accent }} />
                </div>
              </div>

              <div className="mt-2.5 flex items-center justify-between gap-2">
                <div className="min-w-0">
                  <div className="truncate text-[13.5px] font-bold" style={{ color: SAF.text }}>
                    {isAr ? t.nameAr : t.nameEn}
                  </div>
                  <div className="text-[10.5px]" style={{ color: SAF.sub }}>
                    {t.isDefault
                      ? isAr
                        ? 'استعادة الألوان الأصلية'
                        : 'Restore default colors'
                      : `${isAr ? CAT_LABELS[t.category].ar : CAT_LABELS[t.category].en}${t.isAmoled ? ' · AMOLED' : ''}`}
                  </div>
                </div>
                <span
                  className="shrink-0 rounded-full px-2 py-0.5 text-[9.5px] font-semibold"
                  style={{
                    backgroundColor: applied ? 'rgba(48,209,88,0.16)' : SAF.surface,
                    color: applied ? SAF.green : SAF.sub,
                  }}
                >
                  {applied ? (isAr ? 'مطبّقة ✓' : 'Active ✓') : isAr ? 'واجهة Instagram' : 'Instagram UI'}
                </span>
              </div>

              <div className="mt-2.5 flex items-center justify-between">
                <div className="flex items-center gap-1.5">
                  {[t.bg, t.card, t.accent, t.accent2].map((col, idx) => (
                    <span
                      key={`${t.id}-${idx}`}
                      className="h-[15px] w-[15px] rounded-full border border-white/25"
                      style={{ backgroundColor: col }}
                    />
                  ))}
                </div>
                <button
                  type="button"
                  onClick={(e) => {
                    e.stopPropagation();
                    onSelectTheme(t);
                  }}
                  className="inline-flex items-center gap-1 rounded-[10px] px-3 py-1.5 text-[11px] font-bold"
                  style={{
                    background: applied ? 'linear-gradient(90deg, #30D158, #16A34A)' : t.isDefault ? SAF.surface : t.accent,
                    color: !applied && !t.isDefault && isBrightHex(t.accent) ? '#0A0A0C' : '#FFFFFF',
                  }}
                >
                  {applied && <Check size={12} strokeWidth={2.8} />}
                  {applied
                    ? isAr
                      ? 'مطبّقة'
                      : 'Applied'
                    : t.isDefault
                      ? isAr
                        ? 'استعادة'
                        : 'Restore'
                      : isAr
                        ? 'تطبيق السمة'
                        : 'Apply'}
                </button>
              </div>
            </div>
          );
        })}
      </div>

      {filtered.length === 0 && (
        <div
          className="rounded-[18px] p-5 text-center"
          style={{ backgroundColor: SAF.card, border: `0.7px solid ${SAF.stroke}` }}
        >
          <div className="text-[13px] font-semibold" style={{ color: SAF.text }}>
            {isAr ? 'لا توجد سمات مطابقة' : 'No matching themes'}
          </div>
        </div>
      )}

      <p className="px-2 pt-1 text-center text-[10px] leading-relaxed" style={{ color: SAF.sub }}>
        {isAr
          ? 'تعمل السمات عبر محرك InstagramThemeEngine على نوافذ إنستغرام وأشرطته وخلفياته وأيقونات التبويب وعناصر التحكم أثناء التشغيل دون إعادة بناء APK. بعض عناصر Compose/Canvas والوسائط تبقى بألوان إنستغرام الأصلية.'
          : 'Themes run via InstagramThemeEngine on Instagram windows, bars, neutral surfaces, tab icons, and controls without rebuilding the APK. Some Compose/Canvas internals and media keep Instagram defaults.'}
      </p>
    </div>
  );
}
