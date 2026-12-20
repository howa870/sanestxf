import { Check, ChevronLeft, ChevronRight, Download, Search, Type, X } from 'lucide-react';
import { useMemo, useState } from 'react';
import {
  DEMO_STORE_ITEMS,
  type PreviewLang,
  type PreviewTheme,
} from '../data/safsataData';

interface FontsStorePreviewProps {
  theme: PreviewTheme;
  lang: PreviewLang;
  onBack: () => void;
  onToast: (msg: string) => void;
}

type StoreFilter = 'all' | 'font' | 'emoji';

export function FontsStorePreview({ theme, lang, onBack, onToast }: FontsStorePreviewProps) {
  const isDark = theme === 'dark';
  const isAr = lang === 'ar';
  const BackIcon = isAr ? ChevronRight : ChevronLeft;

  const [query, setQuery] = useState('');
  const [filter, setFilter] = useState<StoreFilter>('all');
  const [downloadedIds, setDownloadedIds] = useState<Record<string, boolean>>(() => {
    const init: Record<string, boolean> = {};
    for (const item of DEMO_STORE_ITEMS) {
      if (item.initialDownloaded) init[item.id] = true;
    }
    return init;
  });
  const [progressMap, setProgressMap] = useState<Record<string, number>>({});
  const [appliedId, setAppliedId] = useState<string | null>(null);

  const counts = useMemo(() => {
    const all = DEMO_STORE_ITEMS.length;
    const emoji = DEMO_STORE_ITEMS.filter((i) => i.kind === 'emoji').length;
    return { all, font: all - emoji, emoji };
  }, []);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return DEMO_STORE_ITEMS.filter((item) => {
      const kindOk = filter === 'all' || item.kind === filter;
      const textOk =
        !q ||
        item.name.toLowerCase().includes(q) ||
        item.source.toLowerCase().includes(q);
      return kindOk && textOk;
    });
  }, [query, filter]);

  const cardBg = isDark ? '#15151A' : '#FFFFFF';
  const cardBorder = isDark ? 'rgba(255,255,255,0.09)' : 'rgba(0,0,0,0.07)';
  const surfaceBg = isDark ? '#1C1C22' : '#EFEFF4';
  const previewBg = isDark ? '#0C0C10' : '#F6F6FA';
  const textColor = isDark ? '#FFFFFF' : '#111114';
  const subColor = isDark ? '#98989F' : '#6C6C70';

  const startDownload = (id: string, name: string, kind: 'font' | 'emoji') => {
    if (progressMap[id] !== undefined) return;
    setProgressMap((p) => ({ ...p, [id]: 12 }));
    let pct = 12;
    const timer = window.setInterval(() => {
      pct = Math.min(100, pct + 22);
      if (pct >= 100) {
        window.clearInterval(timer);
        setProgressMap((p) => {
          const next = { ...p };
          delete next[id];
          return next;
        });
        setDownloadedIds((d) => ({ ...d, [id]: true }));
        setAppliedId(id);
        onToast(
          isAr
            ? `تم تطبيق ${kind === 'emoji' ? 'إيموجي' : 'خط'} ${name}`
            : `Applied ${name}`,
        );
      } else {
        setProgressMap((p) => ({ ...p, [id]: pct }));
      }
    }, 180);
  };

  const tabs: { id: StoreFilter; label: string; count: number }[] = [
    { id: 'all', label: isAr ? 'الكل' : 'All', count: counts.all },
    { id: 'font', label: isAr ? 'الخطوط' : 'Fonts', count: counts.font },
    { id: 'emoji', label: isAr ? 'الإيموجي' : 'Emoji', count: counts.emoji },
  ];

  return (
    <div className="space-y-3 pt-1 pb-2">
      {/* Top Bar */}
      <div className="flex items-center justify-between">
        <button
          type="button"
          onClick={onBack}
          aria-label={isAr ? 'رجوع' : 'Back'}
          className="tap-scale flex h-[34px] w-[34px] items-center justify-center rounded-full"
          style={{
            backgroundColor: surfaceBg,
            border: `0.7px solid ${cardBorder}`,
            color: textColor,
          }}
        >
          <BackIcon size={18} strokeWidth={2.2} />
        </button>
        <div
          className="rounded-full px-3 py-1 text-[11px] font-semibold"
          style={{
            backgroundColor: surfaceBg,
            border: `0.7px solid ${cardBorder}`,
            color: isDark ? '#D4D4DC' : '#3A3A3C',
          }}
        >
          {isAr ? `${counts.all} عنصر` : `${counts.all} items`}
        </div>
      </div>

      {/* Hero Card */}
      <div
        className="rounded-[22px] border border-white/15 p-4 text-white"
        style={{
          background: isDark
            ? 'linear-gradient(135deg, #1E1F3A 0%, #1D4ED8 48%, #6D28D9 100%)'
            : 'linear-gradient(135deg, #2563EB 0%, #007AFF 50%, #7C3AED 100%)',
          boxShadow: 'inset 0 1px 0 rgba(255,255,255,0.22), 0 12px 26px -14px rgba(109,40,217,0.55)',
        }}
      >
        <div className="flex items-center gap-3">
          <div className="relative flex h-[46px] w-[46px] shrink-0 items-center justify-center rounded-[14px] border border-white/25 bg-gradient-to-br from-[#3B82F6] to-[#7C3AED] shadow-inner">
            <span className="text-[18px] font-bold tracking-tight">Aa</span>
            <span className="absolute top-1.5 right-1.5 h-1.5 w-1.5 rounded-full bg-sky-300" />
          </div>
          <div className="min-w-0 flex-1 text-start">
            <h2 className="truncate text-[17.5px] font-bold leading-tight">
              {isAr ? 'متجر الخطوط والإيموجي' : 'Fonts & Emoji Store'}
            </h2>
            <p className="mt-0.5 truncate text-[11px] text-white/80">
              {isAr ? 'SAFSATA • معاينة حقيقية قبل التحميل' : 'SAFSATA • Curated fonts & emoji'}
            </p>
          </div>
        </div>
        <p className="mt-2.5 text-start text-[11.5px] leading-relaxed text-white/85">
          {isAr
            ? 'تصفح الخطوط ومجموعات الإيموجي بمعاينة أنيقة، ثم اضغط تحميل للتثبيت والتطبيق مباشرة.'
            : 'Browse fonts and emoji sets with clean previews, then download to install and apply.'}
        </p>
      </div>

      {/* Rounded Search Input */}
      <div
        className="flex h-[44px] items-center gap-2 rounded-[15px] px-3"
        style={{ backgroundColor: surfaceBg, border: `0.7px solid ${cardBorder}` }}
      >
        <Search size={16} style={{ color: subColor }} className="shrink-0" />
        <input
          type="text"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder={isAr ? 'ابحث عن خط أو إيموجي…' : 'Search fonts or emoji…'}
          className="min-w-0 flex-1 bg-transparent text-[13.5px] outline-none placeholder:opacity-70"
          style={{ color: textColor }}
        />
        {query && (
          <button
            type="button"
            onClick={() => setQuery('')}
            aria-label={isAr ? 'مسح البحث' : 'Clear search'}
            className="flex h-[22px] w-[22px] items-center justify-center rounded-full bg-white/15 text-white"
          >
            <X size={12} />
          </button>
        )}
      </div>

      {/* Segmented Category Filter */}
      <div
        className="grid grid-cols-3 gap-1 rounded-[15px] p-1"
        style={{
          backgroundColor: isDark ? '#141418' : '#E5E5EA',
          border: `0.7px solid ${cardBorder}`,
        }}
      >
        {tabs.map((tab) => {
          const active = filter === tab.id;
          return (
            <button
              key={tab.id}
              type="button"
              onClick={() => setFilter(tab.id)}
              aria-pressed={active}
              className="tap-scale truncate rounded-[11px] px-2 py-2 text-[12px] font-semibold transition-all"
              style={
                active
                  ? {
                      background: 'linear-gradient(90deg, #0A84FF 0%, #6E5CE6 100%)',
                      color: '#FFFFFF',
                      boxShadow: '0 4px 12px -4px rgba(10,132,255,0.55)',
                    }
                  : { color: subColor }
              }
            >
              {tab.label} ({tab.count})
            </button>
          );
        })}
      </div>

      {/* Empty Search State */}
      {filtered.length === 0 ? (
        <div
          className="flex flex-col items-center rounded-[20px] px-4 py-8 text-center"
          style={{ backgroundColor: cardBg, border: `0.7px solid ${cardBorder}` }}
        >
          <Type size={26} style={{ color: subColor }} className="mb-2 opacity-60" />
          <div className="text-[13.5px] font-semibold" style={{ color: textColor }}>
            {isAr ? 'لا توجد نتائج مطابقة لبحثك' : 'No matching items'}
          </div>
          <button
            type="button"
            onClick={() => {
              setFilter('all');
              setQuery('');
            }}
            className="tap-scale mt-3 rounded-[11px] px-4 py-1.5 text-[12px] font-semibold"
            style={{ backgroundColor: surfaceBg, color: textColor }}
          >
            {isAr ? 'عرض الكل' : 'Show all'}
          </button>
        </div>
      ) : (
        <div className="space-y-3">
          {filtered.map((item) => {
            const isEmoji = item.kind === 'emoji';
            const isDownloaded = Boolean(downloadedIds[item.id]);
            const pct = progressMap[item.id];
            const isDownloading = pct !== undefined;
            const isApplied = appliedId === item.id;

            return (
              <div
                key={item.id}
                className="rounded-[20px] p-3.5 transition-all"
                style={{ backgroundColor: cardBg, border: `0.7px solid ${cardBorder}` }}
              >
                {/* Header: Name + Isolated Size Pill */}
                <div className="flex items-start justify-between gap-2.5">
                  <div
                    className="min-w-0 flex-1 text-start text-[15px] font-bold leading-snug"
                    style={{ color: textColor }}
                  >
                    {item.name}
                  </div>
                  <span
                    dir="ltr"
                    className="shrink-0 rounded-[9px] px-2 py-0.5 text-[11px] font-semibold"
                    style={{
                      backgroundColor: isDark ? '#23232B' : '#EFEFF4',
                      border: `0.7px solid ${cardBorder}`,
                      color: isDark ? '#D4D4DC' : '#3A3A3C',
                    }}
                  >
                    {item.sizeMb}
                  </span>
                </div>

                {/* Meta Badges: Type + Status + Source */}
                <div className="mt-2 flex flex-wrap items-center gap-1.5">
                  <span
                    className="rounded-full px-2 py-0.5 text-[10.5px] font-semibold"
                    style={
                      isEmoji
                        ? { backgroundColor: 'rgba(245,158,11,0.16)', color: isDark ? '#FCD34D' : '#B45309' }
                        : { backgroundColor: 'rgba(110,92,230,0.18)', color: isDark ? '#C4B5FD' : '#5B21B6' }
                    }
                  >
                    {isEmoji ? (isAr ? 'إيموجي' : 'Emoji') : `${isAr ? 'خط' : 'Font'} • ${item.format}`}
                  </span>
                  <span
                    className="inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[10.5px] font-semibold"
                    style={
                      isDownloaded
                        ? { backgroundColor: 'rgba(48,209,88,0.15)', color: isDark ? '#6EE7B7' : '#15803D' }
                        : { backgroundColor: isDark ? '#22222A' : '#EFEFF4', color: subColor }
                    }
                  >
                    {isDownloaded && <Check size={10} strokeWidth={3} />}
                    {isDownloaded
                      ? isAr ? 'تم التحميل' : 'Downloaded'
                      : isAr ? 'غير محمّل' : 'Not downloaded'}
                  </span>
                  <span className="truncate text-[10.5px]" style={{ color: subColor }}>
                    {item.source}
                  </span>
                </div>

                {/* Preview Showcase */}
                <div
                  className="mt-2.5 rounded-[13px] px-3 py-2.5 text-center"
                  style={{ backgroundColor: previewBg, border: `0.7px solid ${cardBorder}` }}
                >
                  {isEmoji ? (
                    <>
                      <div className="text-[19px] leading-relaxed tracking-wider">
                        😀 😂 ❤️ 🔥 🥰 👍🏽 ✨ 🎉 🥹 🇮🇶
                      </div>
                      <div className="mt-1 text-[10.5px]" style={{ color: subColor }}>
                        {isAr ? 'معاينة الإيموجي داخل الواجهة' : 'Emoji preview'}
                      </div>
                    </>
                  ) : (
                    <>
                      <div
                        className="truncate text-[15px] font-semibold"
                        style={{ color: textColor, fontFamily: item.previewFont }}
                      >
                        أبجد هوز حطي كلمن • ١٢٣٤٥٦
                      </div>
                      <div
                        dir="ltr"
                        className="mt-1 truncate text-[12px]"
                        style={{ color: isDark ? '#C8C8D4' : '#4A4A52', fontFamily: item.previewFont }}
                      >
                        Aa Bb Cc • SAFSATA • 0123456789
                      </div>
                    </>
                  )}
                </div>

                {/* Download Progress */}
                {isDownloading && (
                  <div className="mt-2.5">
                    <div className="flex items-center justify-between text-[11px]">
                      <span style={{ color: subColor }}>
                        {isAr ? 'جارٍ التحميل والتجهيز…' : 'Downloading…'}
                      </span>
                      <span dir="ltr" className="font-semibold text-[#60A5FA] tabular-nums">
                        {pct}%
                      </span>
                    </div>
                    <div className="mt-1 h-[5.5px] w-full overflow-hidden rounded-full bg-white/10">
                      <div
                        className="h-full rounded-full transition-all duration-150"
                        style={{
                          width: `${pct}%`,
                          background: 'linear-gradient(90deg, #0A84FF 0%, #7C5CFC 100%)',
                        }}
                      />
                    </div>
                  </div>
                )}

                {/* Action Button */}
                <button
                  type="button"
                  disabled={isDownloading}
                  onClick={() => startDownload(item.id, item.name, item.kind)}
                  className="tap-scale mt-3 flex w-full items-center justify-center gap-1.5 rounded-[13px] px-3 py-2.5 text-[13px] font-bold text-white transition-all disabled:opacity-70"
                  style={{
                    background: isApplied
                      ? 'linear-gradient(90deg, #22C55E 0%, #16A34A 100%)'
                      : isDownloading
                        ? 'linear-gradient(90deg, #3A3A44 0%, #2C2C34 100%)'
                        : 'linear-gradient(90deg, #0A84FF 0%, #6E5CE6 100%)',
                    boxShadow: isApplied
                      ? '0 6px 14px -6px rgba(34,197,94,0.55)'
                      : isDownloading
                        ? 'none'
                        : '0 6px 14px -6px rgba(10,132,255,0.55)',
                  }}
                >
                  {isApplied ? (
                    <>
                      <Check size={14} strokeWidth={2.8} />
                      <span>{isAr ? 'مطبّق' : 'Applied'}</span>
                    </>
                  ) : isDownloading ? (
                    <span>{isAr ? 'جارٍ التحميل…' : 'Downloading…'}</span>
                  ) : (
                    <>
                      <Download size={14} strokeWidth={2.4} />
                      <span>
                        {isDownloaded
                          ? isAr ? 'تطبيق الخط الآن' : 'Apply'
                          : isAr ? 'تحميل وتطبيق' : 'Download'}
                      </span>
                    </>
                  )}
                </button>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}
