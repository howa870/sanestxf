import {
  BellOff,
  ChevronLeft,
  ChevronRight,
  Eye,
  EyeOff,
  Home,
  Info,
  Lock,
  MessageSquareWarning,
  PenLine,
  RotateCcw,
  Search,
  Send,
  ShieldCheck,
  SlidersHorizontal,
  Trash2,
} from 'lucide-react';
import { useMemo, useState } from 'react';
import {
  DEMO_CHATS,
  DEMO_DM_ENTRIES,
  INSTAGRAM_HANDLE,
  INSTAGRAM_URL,
  SAFSATA_SECTIONS,
  SECTION_GROUPS,
  TELEGRAM_HANDLE,
  TELEGRAM_URL,
  UI_COPY,
  type IconKey,
  type PreviewLang,
  type PreviewScreen,
  type PreviewTheme,
} from '../data/safsataData';
import {
  getSafsataTheme,
  type SafsataThemeSpec,
} from '../data/safsataThemes';
import { filterDmEntries, filterSections, getPalette } from '../utils/previewFilter';
import { FontsStorePreview } from './FontsStorePreview';
import { IosSwitch } from './IosSwitch';
import { SquircleIcon } from './SquircleIcon';
import { ThemesStorePreview } from './ThemesStorePreview';

interface PhonePreviewProps {
  theme: PreviewTheme;
  lang: PreviewLang;
  screen: PreviewScreen;
  onScreenChange: (screen: PreviewScreen) => void;
  activeTheme?: SafsataThemeSpec;
  onSelectTheme?: (theme: SafsataThemeSpec) => void;
}

interface QuickTileDef {
  id: string;
  kind: 'toggle' | 'screen';
  icon: IconKey;
  gradient: [string, string];
  title: { ar: string; en: string };
  targetScreen?: PreviewScreen;
}

const QUICK_TILES: QuickTileDef[] = [
  {
    id: 'ghost',
    kind: 'toggle',
    icon: 'ghost',
    gradient: ['#7B6BF2', '#5242CC'],
    title: { ar: 'وضع الشبح', en: 'Ghost Mode' },
  },
  {
    id: 'seen',
    kind: 'toggle',
    icon: 'eye_off',
    gradient: ['#5E81F4', '#3957D6'],
    title: { ar: 'إخفاء المشاهدة', en: 'Hide Seen' },
  },
  {
    id: 'postbtn',
    kind: 'toggle',
    icon: 'download',
    gradient: ['#3B9EFF', '#006EE6'],
    title: { ar: 'أزرار التحميل', en: 'Downloads' },
  },
  {
    id: 'hidden_chats',
    kind: 'screen',
    icon: 'lock',
    gradient: ['#E05279', '#B92F57'],
    title: { ar: 'المخفية', en: 'Hidden Chats' },
    targetScreen: 'hidden_chats',
  },
];

export function PhonePreview({
  theme,
  lang,
  screen,
  onScreenChange,
  activeTheme: activeThemeProp,
  onSelectTheme,
}: PhonePreviewProps) {
  const palette = getPalette(theme);
  const copy = UI_COPY[lang];
  const isRtl = lang === 'ar';
  const isDark = theme === 'dark';
  const activeTheme = activeThemeProp ?? getSafsataTheme('default');

  // MenuView state
  const [activeSectionId, setActiveSectionId] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState('');
  const [toggles, setToggles] = useState<Record<string, boolean>>(() => {
    const init: Record<string, boolean> = {};
    for (const s of SAFSATA_SECTIONS) {
      for (const r of s.rows) {
        if (r.kind === 'toggle') init[r.id] = Boolean(r.defaultOn);
      }
    }
    return init;
  });

  // DM History state
  const [dmFilter, setDmFilter] = useState<'all' | 'deleted' | 'edited'>('all');
  const [dmEntries, setDmEntries] = useState(DEMO_DM_ENTRIES);

  // Hidden Chats state
  const [hiddenMute, setHiddenMute] = useState(true);
  const [hiddenSearch, setHiddenSearch] = useState('');
  const [hiddenIds, setHiddenIds] = useState<Record<string, boolean>>(() => {
    const init: Record<string, boolean> = {};
    for (const c of DEMO_CHATS) init[c.id] = c.initialHidden;
    return init;
  });

  // Components showcase state
  const [compSwitchOn, setCompSwitchOn] = useState(true);
  const [compToast, setCompToast] = useState<string | null>(null);

  const filteredSections = useMemo(
    () => filterSections(SAFSATA_SECTIONS, searchQuery, lang),
    [searchQuery, lang],
  );

  const filteredDm = useMemo(
    () => filterDmEntries(dmEntries, dmFilter),
    [dmEntries, dmFilter],
  );

  const showToast = (msg: string) => {
    setCompToast(msg);
    window.setTimeout(() => setCompToast((p) => (p === msg ? null : p)), 1500);
  };

  const toggleFeature = (id: string) => {
    setToggles((prev) => ({ ...prev, [id]: !prev[id] }));
  };

  const openSection = (id: string) => {
    setActiveSectionId(id);
  };

  const goBackToLanding = () => {
    setSearchQuery('');
    setActiveSectionId(null);
  };

  const navigateDock = (target: PreviewScreen) => {
    if (target === 'menu') {
      setActiveSectionId(null);
      setSearchQuery('');
    }
    onScreenChange(target);
  };

  const ChevronIcon = isRtl ? ChevronLeft : ChevronRight;
  const BackIcon = isRtl ? ChevronRight : ChevronLeft;

  const isSearching = searchQuery.trim().length > 0;
  const activeSection = SAFSATA_SECTIONS.find((s) => s.id === activeSectionId) ?? null;

  const hiddenCount = DEMO_CHATS.filter((c) => hiddenIds[c.id]).length;
  const hiddenList = DEMO_CHATS.filter(
    (c) =>
      hiddenIds[c.id] &&
      (!hiddenSearch.trim() || c.name.toLowerCase().includes(hiddenSearch.toLowerCase())),
  );
  const visibleList = DEMO_CHATS.filter(
    (c) =>
      !hiddenIds[c.id] &&
      (!hiddenSearch.trim() || c.name.toLowerCase().includes(hiddenSearch.toLowerCase())),
  );

  const dockItems: { id: PreviewScreen; label: string; Icon: typeof Home }[] = [
    { id: 'menu', label: copy.navHome, Icon: Home },
    { id: 'dm_history', label: copy.navDm, Icon: MessageSquareWarning },
    { id: 'hidden_chats', label: copy.navHidden, Icon: Lock },
    { id: 'about', label: copy.navAbout, Icon: Info },
  ];

  const cardBg = isDark ? '#18181B' : '#FFFFFF';
  const cardBorder = isDark ? 'rgba(255,255,255,0.08)' : 'rgba(0,0,0,0.06)';
  const subtleDivider = isDark ? 'rgba(255,255,255,0.07)' : 'rgba(0,0,0,0.07)';
  const elevatedBg = isDark ? '#242428' : '#E9E9EE';

  return (
    <div className="relative mx-auto w-full max-w-[392px] rounded-[46px] border-[7px] border-[#26262b] bg-[#101014] p-[3px] shadow-[0_32px_85px_rgba(0,0,0,0.68)]">
      {/* Subtle device speaker pill */}
      <div className="pointer-events-none absolute top-[12px] left-1/2 z-30 h-[22px] w-[86px] -translate-x-1/2 rounded-full bg-black" />

      {/* Actual Android screen viewport */}
      <div
        dir={isRtl ? 'rtl' : 'ltr'}
        data-testid="safsata-phone-screen"
        data-theme={theme}
        data-lang={lang}
        data-screen={screen}
        className="relative flex h-[710px] flex-col overflow-hidden rounded-[38px] transition-colors duration-200"
        style={{ backgroundColor: palette.bg, color: palette.text }}
      >
        {/* Status bar */}
        <div
          className="flex h-[38px] shrink-0 items-end justify-between px-6 pb-1 text-[12px] font-semibold tabular-nums"
          style={{ color: palette.text }}
          dir="ltr"
        >
          <span>9:41</span>
          <div className="flex items-center gap-1.5 opacity-85" aria-hidden="true">
            <span className="inline-block h-[8px] w-[14px] rounded-[2px] border border-current opacity-80" />
            <span className="text-[11px]">5G</span>
          </div>
        </div>

        {/* Scrollable screen content */}
        <div className="phone-scroll flex-1 overflow-y-auto px-4 pb-20 pt-1.5">
          {screen === 'menu' && (
            <div>
              {/* Refined compact hero header */}
              <div
                className="relative overflow-hidden rounded-[22px] px-4 py-4 text-white"
                style={{
                  background: isDark
                    ? 'linear-gradient(135deg, #1E1F3A 0%, #1F3C88 45%, #5B3FA3 100%)'
                    : 'linear-gradient(135deg, #2B459E 0%, #007AFF 52%, #6D4AD6 100%)',
                  boxShadow: isDark
                    ? 'inset 0 1px 0 rgba(255,255,255,0.2), 0 10px 24px -10px rgba(91,63,163,0.45)'
                    : 'inset 0 1px 0 rgba(255,255,255,0.32), 0 10px 24px -12px rgba(0,122,255,0.45)',
                }}
              >
                <div className="flex items-center gap-3.5">
                  {/* Layered emblem mark */}
                  <div
                    className="flex h-[50px] w-[50px] shrink-0 items-center justify-center rounded-[16px] border border-white/25 bg-white/15 backdrop-blur-md"
                    style={{
                      boxShadow: 'inset 0 1px 0 rgba(255,255,255,0.35)',
                    }}
                  >
                    <svg width="26" height="26" viewBox="0 0 28 28" fill="none" aria-hidden="true">
                      <path
                        d="M19.5 8.5C19.5 6.8 17.5 5.5 14.5 5.5C11.2 5.5 8.8 7 8.8 9.2C8.8 11.4 11 12.4 14.5 13.1C18 13.8 20.2 14.9 20.2 17.5C20.2 20.2 17.6 22 14 22C10.5 22 8.2 20.4 8 18.2"
                        stroke="white"
                        strokeWidth="2.8"
                        strokeLinecap="round"
                      />
                    </svg>
                  </div>
                  <div className="min-w-0 flex-1 text-start">
                    <a
                      href={TELEGRAM_URL}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="inline-block text-[22px] font-bold leading-none tracking-[-0.02em] text-white hover:opacity-90"
                    >
                      SAFSATA
                    </a>
                    <div className="mt-1.5 text-[11.5px] font-medium text-white/80">
                      <span dir="ltr">{copy.versionText}</span>
                    </div>
                  </div>
                </div>
                <div className="mt-3 border-t border-white/15 pt-2 text-center text-[12px] text-white/90" dir="rtl">
                  {copy.salawat}
                </div>
              </div>

              {/* Search box */}
              <div className="relative mt-3">
                <label className="sr-only" htmlFor="phone-settings-search">
                  {copy.searchPlaceholder}
                </label>
                <Search
                  className="pointer-events-none absolute top-1/2 h-4 w-4 -translate-y-1/2"
                  style={{ color: palette.sub, insetInlineStart: '14px' }}
                  aria-hidden="true"
                />
                <input
                  id="phone-settings-search"
                  type="search"
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  placeholder={copy.searchPlaceholder}
                  className={`h-[42px] w-full rounded-[13px] ps-10 pe-4 text-[14px] outline-none transition-shadow focus:ring-2 focus:ring-[#0A84FF]/60 ${
                    isDark ? 'placeholder:text-[#8E8E93]' : 'placeholder:text-[#6C6C70]'
                  }`}
                  style={{
                    backgroundColor: isDark ? '#18181B' : '#E7E7EC',
                    border: `0.7px solid ${cardBorder}`,
                    color: palette.text,
                  }}
                />
              </div>

              {/* Back row when inside a category or searching */}
              {(activeSection || isSearching) && (
                <button
                  type="button"
                  onClick={goBackToLanding}
                  className="tap-scale mt-2.5 flex w-full items-center gap-1 rounded-xl px-1.5 py-2 text-[15px] font-semibold focus-visible:outline-2 focus-visible:outline-[#0A84FF]"
                  style={{ color: palette.accent }}
                >
                  <BackIcon size={20} strokeWidth={2.2} />
                  <span>{copy.back}</span>
                </button>
              )}

              {/* Landing view: 2x2 Quick Controls Bento + 3 Grouped Categories */}
              {!activeSection && !isSearching && (
                <div>
                  {/* Quick Controls 2x2 Bento */}
                  <div className="mt-4">
                    <div
                      className="mb-2 px-1 text-[11.5px] font-semibold tracking-wide"
                      style={{ color: palette.sub }}
                    >
                      {copy.quickLabel}
                    </div>
                    <div className="grid grid-cols-2 gap-2.5">
                      {QUICK_TILES.map((tile) => {
                        const isOn = tile.kind === 'toggle' ? Boolean(toggles[tile.id]) : false;
                        return (
                          <button
                            key={tile.id}
                            type="button"
                            onClick={() => {
                              if (tile.kind === 'toggle') {
                                toggleFeature(tile.id);
                              } else if (tile.targetScreen) {
                                onScreenChange(tile.targetScreen);
                              }
                            }}
                            aria-pressed={tile.kind === 'toggle' ? isOn : undefined}
                            className="tap-scale relative flex items-center gap-2.5 rounded-[17px] p-2.5 text-start transition-colors focus-visible:outline-2 focus-visible:outline-[#0A84FF]"
                            style={{
                              backgroundColor: isOn
                                ? isDark
                                  ? `${tile.gradient[0]}26`
                                  : `${tile.gradient[0]}14`
                                : cardBg,
                              border: isOn
                                ? `1px solid ${tile.gradient[0]}66`
                                : `0.7px solid ${cardBorder}`,
                              boxShadow: isDark
                                ? 'none'
                                : '0 2px 8px -4px rgba(0,0,0,0.08)',
                            }}
                          >
                            <SquircleIcon
                              icon={tile.icon}
                              gradient={
                                tile.kind === 'toggle' && !isOn
                                  ? isDark
                                    ? ['#3A3A3F', '#2C2C30']
                                    : ['#AEAEB2', '#8E8E93']
                                  : tile.gradient
                              }
                              size={36}
                              subtle={tile.kind === 'toggle' && !isOn}
                            />
                            <div className="min-w-0 flex-1">
                              <div
                                className="truncate text-[12.5px] font-semibold leading-tight"
                                style={{ color: palette.text }}
                              >
                                {tile.title[lang]}
                              </div>
                              <div
                                className="mt-0.5 text-[11px] font-medium"
                                style={{
                                  color:
                                    tile.kind === 'toggle'
                                      ? isOn
                                        ? isDark
                                          ? '#6EE7A0'
                                          : '#1C8C47'
                                        : palette.sub
                                      : palette.sub,
                                }}
                              >
                                {tile.kind === 'toggle' ? (
                                  isOn ? copy.on : copy.off
                                ) : (
                                  <span className="inline-flex items-center gap-1">
                                    <span dir="ltr">{copy.maskedHint}</span>
                                    <span>·</span>
                                    <span className="tabular-nums">{hiddenCount}</span>
                                  </span>
                                )}
                              </div>
                            </div>
                          </button>
                        );
                      })}
                    </div>
                  </div>

                  {/* 3 Grouped Category Cards */}
                  {SECTION_GROUPS.map((grp) => {
                    const groupSections = SAFSATA_SECTIONS.filter((s) => s.group === grp.id);
                    return (
                      <div key={grp.id} className="mt-4">
                        <div
                          className="mb-1.5 px-1.5 text-[11.5px] font-semibold tracking-wide"
                          style={{ color: palette.sub }}
                        >
                          {grp.label[lang]}
                        </div>
                        <div
                          className="overflow-hidden rounded-[20px]"
                          style={{
                            backgroundColor: cardBg,
                            border: `0.7px solid ${cardBorder}`,
                            boxShadow: isDark
                              ? 'none'
                              : '0 2px 10px -6px rgba(0,0,0,0.08)',
                          }}
                        >
                          {groupSections.map((s, idx) => (
                            <div key={s.id}>
                              {idx > 0 && (
                                <div
                                  className="h-[0.7px]"
                                  style={{
                                    backgroundColor: subtleDivider,
                                    marginInlineStart: '64px',
                                  }}
                                />
                              )}
                              <button
                                type="button"
                                onClick={() => openSection(s.id)}
                                className="tap-scale flex min-h-[60px] w-full items-center gap-3.5 px-3.5 py-2.5 text-start transition-colors hover:bg-black/[0.02] dark:hover:bg-white/[0.03] focus-visible:outline-2 focus-visible:outline-inset focus-visible:outline-[#0A84FF]"
                              >
                                <SquircleIcon icon={s.icon} gradient={s.gradient} size={36} />
                                <div className="min-w-0 flex-1">
                                  <div
                                    className="truncate text-[14.5px] font-semibold leading-snug"
                                    style={{ color: palette.text }}
                                  >
                                    {s.title[lang]}
                                  </div>
                                  <div
                                    className="truncate text-[11.5px] leading-snug"
                                    style={{ color: palette.sub }}
                                  >
                                    {s.subtitle[lang]}
                                  </div>
                                </div>
                                <span
                                  className="shrink-0 text-[12px] font-medium tabular-nums"
                                  style={{ color: palette.sub }}
                                >
                                  {s.rows.length}
                                </span>
                                <ChevronIcon
                                  size={17}
                                  strokeWidth={2.2}
                                  style={{ color: palette.sub, opacity: 0.7 }}
                                  aria-hidden="true"
                                />
                              </button>
                            </div>
                          ))}
                        </div>
                      </div>
                    );
                  })}

                  {/* Official Telegram Channel Card */}
                  <div
                    className="mt-4 rounded-[22px] p-3.5"
                    style={{
                      background: isDark
                        ? 'linear-gradient(145deg, #0D1E33 0%, #0A2540 58%, #0E3459 100%)'
                        : 'linear-gradient(145deg, #E8F4FD 0%, #DCEEFF 100%)',
                      border: isDark
                        ? '1px solid rgba(56,189,248,0.28)'
                        : '1px solid rgba(0,136,204,0.24)',
                      boxShadow: isDark
                        ? 'inset 0 1px 0 rgba(255,255,255,0.08), 0 10px 24px -14px rgba(14,165,233,0.45)'
                        : '0 6px 18px -12px rgba(0,136,204,0.35)',
                    }}
                  >
                    <div className="flex items-center gap-3">
                      <div className="flex h-[42px] w-[42px] shrink-0 items-center justify-center rounded-full bg-gradient-to-b from-[#37BBFE] to-[#007DBB] text-white shadow-[0_4px_12px_-3px_rgba(0,136,204,0.65)]">
                        <Send size={19} strokeWidth={2.2} />
                      </div>
                      <div className="min-w-0 flex-1 text-start">
                        <div
                          className="truncate text-[14.5px] font-bold leading-tight"
                          style={{ color: isDark ? '#FFFFFF' : '#0B2545' }}
                        >
                          {copy.tgTitle}
                        </div>
                        <div
                          className="mt-0.5 text-[12px] font-medium"
                          style={{ color: isDark ? '#58C4FF' : '#0077B6' }}
                          dir="ltr"
                        >
                          {TELEGRAM_HANDLE}
                        </div>
                      </div>
                    </div>
                    <a
                      href={TELEGRAM_URL}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="tap-scale mt-3 flex w-full items-center justify-center gap-2 rounded-[14px] px-3.5 py-2.5 text-[13px] font-bold text-white transition-opacity hover:opacity-95"
                      style={{
                        background: 'linear-gradient(90deg, #0088CC 0%, #2AABEE 100%)',
                        boxShadow: '0 6px 14px -6px rgba(42,171,238,0.6)',
                      }}
                    >
                      <Send size={14} strokeWidth={2.3} />
                      <span>{copy.tgJoin}</span>
                    </a>
                  </div>

                  {/* Official Instagram Card (unified with Telegram card) */}
                  <a
                    href={INSTAGRAM_URL}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="tap-scale mt-3 block rounded-[22px] p-3.5 transition-opacity hover:opacity-95"
                    style={{
                      background: isDark
                        ? 'linear-gradient(145deg, #231326 0%, #1B1022 58%, #140D1B 100%)'
                        : 'linear-gradient(145deg, #FFF1F6 0%, #F7E9FF 100%)',
                      border: isDark
                        ? '1px solid rgba(221,42,123,0.34)'
                        : '1px solid rgba(193,53,132,0.24)',
                      boxShadow: isDark
                        ? 'inset 0 1px 0 rgba(255,255,255,0.08), 0 10px 24px -14px rgba(221,42,123,0.45)'
                        : '0 6px 18px -12px rgba(193,53,132,0.3)',
                    }}
                  >
                    <div className="flex items-center gap-3">
                      <div
                        className="flex h-[42px] w-[42px] shrink-0 items-center justify-center rounded-[13px] text-white shadow-[0_4px_12px_-3px_rgba(221,42,123,0.65)]"
                        style={{
                          background: 'radial-gradient(circle at 30% 107%, #feda77 0%, #f58529 25%, #dd2a7b 50%, #8134af 75%, #515bd4 100%)',
                        }}
                      >
                        <svg width="21" height="21" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.1" aria-hidden="true">
                          <rect x="3.5" y="3.5" width="17" height="17" rx="5" />
                          <circle cx="12" cy="12" r="3.8" />
                          <circle cx="17.2" cy="6.8" r="1" fill="currentColor" stroke="none" />
                        </svg>
                      </div>
                      <div className="min-w-0 flex-1 text-start">
                        <div
                          className="truncate text-[14.5px] font-bold leading-tight"
                          style={{ color: isDark ? '#FFFFFF' : '#2B1126' }}
                        >
                          {copy.igTitle}
                        </div>
                        <div
                          className="mt-0.5 text-[12px] font-medium"
                          style={{ color: isDark ? '#FF8BB3' : '#B02266' }}
                          dir="ltr"
                        >
                          {INSTAGRAM_HANDLE}
                        </div>
                      </div>
                    </div>
                    <div
                      className="mt-3 flex w-full items-center justify-center gap-2 rounded-[14px] px-3.5 py-2.5 text-[13px] font-bold text-white"
                      style={{
                        background: 'linear-gradient(90deg, #F58529 0%, #DD2A7B 52%, #8134AF 100%)',
                        boxShadow: '0 6px 14px -6px rgba(221,42,123,0.6)',
                      }}
                    >
                      <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" aria-hidden="true">
                        <rect x="3.5" y="3.5" width="17" height="17" rx="5" />
                        <circle cx="12" cy="12" r="3.8" />
                        <circle cx="17.2" cy="6.8" r="1" fill="currentColor" stroke="none" />
                      </svg>
                      <span>{copy.igJoin}</span>
                    </div>
                  </a>
                </div>
              )}

              {/* Section detail view or Search results */}
              {(activeSection || isSearching) && (
                <div>
                  {isSearching && filteredSections.length === 0 ? (
                    <div
                      className="flex flex-col items-center py-12 text-center"
                      style={{ color: palette.sub }}
                    >
                      <Search size={28} strokeWidth={1.6} className="mb-2 opacity-50" />
                      <div className="text-[14.5px]">{copy.noResults}</div>
                    </div>
                  ) : (
                    (isSearching
                      ? filteredSections
                      : activeSection
                        ? [{ section: activeSection, rows: activeSection.rows }]
                        : []
                    ).map(({ section, rows }) => (
                      <div key={section.id} className="mt-2.5">
                        <div className="flex items-center gap-2.5 px-1.5 pb-2 pt-1">
                          <SquircleIcon icon={section.icon} gradient={section.gradient} size={22} subtle />
                          <span className="text-[13px] font-semibold" style={{ color: palette.sub }}>
                            {section.title[lang]}
                          </span>
                        </div>
                        <div
                          className="overflow-hidden rounded-[20px]"
                          style={{
                            backgroundColor: cardBg,
                            border: `0.7px solid ${cardBorder}`,
                          }}
                        >
                          {rows.map((row, idx) => (
                            <div key={row.id}>
                              {idx > 0 && (
                                <div
                                  className="h-[0.7px]"
                                  style={{
                                    backgroundColor: subtleDivider,
                                    marginInlineStart: '64px',
                                  }}
                                />
                              )}
                              {row.kind === 'toggle' ? (
                                <div
                                  onClick={() => toggleFeature(row.id)}
                                  className="tap-scale flex min-h-[60px] cursor-pointer items-center gap-3.5 px-3.5 py-2.5"
                                >
                                  <SquircleIcon icon={row.icon} gradient={row.gradient} size={35} />
                                  <div className="min-w-0 flex-1">
                                    <div className="text-[14px] font-semibold leading-snug" style={{ color: palette.text }}>
                                      {row.title[lang]}
                                    </div>
                                    {row.desc && (
                                      <div className="mt-0.5 text-[11.5px] leading-snug" style={{ color: palette.sub }}>
                                        {row.desc[lang]}
                                      </div>
                                    )}
                                  </div>
                                  <IosSwitch
                                    checked={Boolean(toggles[row.id])}
                                    onColor={palette.switchOn}
                                    offColor={palette.switchOff}
                                    label={row.title[lang]}
                                    onToggle={() => toggleFeature(row.id)}
                                  />
                                </div>
                              ) : (
                                <button
                                  type="button"
                                  onClick={() => {
                                    if (row.targetScreen) {
                                      onScreenChange(row.targetScreen);
                                    } else {
                                      showToast(row.title[lang]);
                                    }
                                  }}
                                  className="tap-scale flex min-h-[60px] w-full items-center gap-3.5 px-3.5 py-2.5 text-start focus-visible:outline-2 focus-visible:outline-inset focus-visible:outline-[#0A84FF]"
                                >
                                  <SquircleIcon icon={row.icon} gradient={row.gradient} size={35} />
                                  <div className="min-w-0 flex-1">
                                    <div className="text-[14px] font-semibold leading-snug" style={{ color: palette.text }}>
                                      {row.title[lang]}
                                    </div>
                                    {row.desc && (
                                      <div className="mt-0.5 text-[11.5px] leading-snug" style={{ color: palette.sub }}>
                                        {row.desc[lang]}
                                      </div>
                                    )}
                                  </div>
                                  <ChevronIcon
                                    size={17}
                                    strokeWidth={2.2}
                                    style={{ color: palette.sub, opacity: 0.7 }}
                                    aria-hidden="true"
                                  />
                                </button>
                              )}
                            </div>
                          ))}
                        </div>
                      </div>
                    ))
                  )}
                </div>
              )}
            </div>
          )}

          {screen === 'dm_history' && (
            <div>
              <div className="mb-3 flex items-center justify-between gap-2 pt-1">
                <h2 className="text-[21px] font-bold tracking-[-0.01em]" style={{ color: palette.text }}>
                  {copy.dmTitle}
                </h2>
                <button
                  type="button"
                  onClick={() => setDmEntries([])}
                  className="tap-scale inline-flex items-center gap-1.5 rounded-xl px-3 py-1.5 text-[12.5px] font-semibold"
                  style={{ color: palette.danger, backgroundColor: `${palette.danger}1A` }}
                >
                  <Trash2 size={14} strokeWidth={2.2} />
                  <span>{copy.dmClear}</span>
                </button>
              </div>

              {/* Segmented filter bar */}
              <div
                className="grid grid-cols-3 gap-1 rounded-[13px] p-1"
                style={{ backgroundColor: elevatedBg }}
              >
                {(
                  [
                    ['all', copy.dmAll],
                    ['deleted', copy.dmDeleted],
                    ['edited', copy.dmEdited],
                  ] as const
                ).map(([key, label]) => {
                  const active = dmFilter === key;
                  return (
                    <button
                      key={key}
                      type="button"
                      onClick={() => setDmFilter(key)}
                      className="tap-scale rounded-[10px] py-1.5 text-[12.5px] font-semibold transition-all"
                      style={{
                        backgroundColor: active ? cardBg : 'transparent',
                        color: active ? palette.text : palette.sub,
                        boxShadow: active ? '0 1px 4px rgba(0,0,0,0.12)' : 'none',
                      }}
                    >
                      {label}
                    </button>
                  );
                })}
              </div>

              {filteredDm.length === 0 ? (
                <div className="mt-10 flex flex-col items-center px-4 text-center" style={{ color: palette.sub }}>
                  <MessageSquareWarning size={32} strokeWidth={1.6} className="mb-3 opacity-45" />
                  <p className="text-[13.5px] leading-relaxed">{copy.dmEmpty}</p>
                </div>
              ) : (
                <div className="mt-3.5 space-y-2.5">
                  {filteredDm.map((entry) => {
                    const isDeleted = entry.kind === 'deleted';
                    return (
                      <div
                        key={entry.id}
                        className="rounded-[18px] p-3.5 text-[13.5px] leading-relaxed"
                        style={{
                          backgroundColor: cardBg,
                          border: `0.7px solid ${cardBorder}`,
                          color: isDark ? '#F2F2F7' : '#111114',
                        }}
                      >
                        <div className="flex items-center gap-2.5">
                          <SquircleIcon
                            icon={isDeleted ? 'slash' : 'note'}
                            gradient={isDeleted ? ['#FF5E57', '#D63031'] : ['#3B9EFF', '#006EE6']}
                            size={28}
                            subtle
                          />
                          <div className="min-w-0 flex-1">
                            <div className="flex items-center justify-between gap-2">
                              <span
                                className="text-[12px] font-semibold"
                                style={{ color: isDeleted ? palette.danger : palette.accent }}
                              >
                                {isDeleted ? copy.dmTagDeleted : copy.dmTagEdited}
                              </span>
                              <span className="text-[11px] tabular-nums" style={{ color: palette.sub }} dir="ltr">
                                {entry.at}
                              </span>
                            </div>
                            <div className="text-[11px]" style={{ color: palette.sub }}>
                              @{entry.sender} · {copy.dmSent} <span dir="ltr">{entry.sent.slice(11)}</span>
                            </div>
                          </div>
                        </div>

                        {entry.kind === 'edited' ? (
                          <div className="mt-2.5 space-y-1.5 rounded-[12px] p-2.5 text-[13px]" style={{ backgroundColor: elevatedBg }}>
                            <div className="flex items-start gap-2">
                              <PenLine size={13} className="mt-1 shrink-0 opacity-60" style={{ color: palette.sub }} />
                              <div>
                                <span style={{ color: palette.sub }}>{copy.dmBefore}: </span>
                                <span className="line-through opacity-75">{entry.oldText}</span>
                              </div>
                            </div>
                            <div className="flex items-start gap-2">
                              <PenLine size={13} className="mt-1 shrink-0" style={{ color: palette.accent }} />
                              <div>
                                <span style={{ color: palette.sub }}>{copy.dmAfter}: </span>
                                <span className="font-medium">{entry.text}</span>
                              </div>
                            </div>
                          </div>
                        ) : (
                          <div className="mt-2.5 text-[13.5px]">{entry.text}</div>
                        )}
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          )}

          {screen === 'hidden_chats' && (
            <div>
              <h2 className="pt-1 text-[21px] font-bold tracking-[-0.01em]" style={{ color: palette.text }}>
                {copy.hiddenTitle}
              </h2>

              {/* Secret code protection card */}
              <div
                className="mt-3 flex items-center gap-3 rounded-[18px] p-3.5"
                style={{
                  backgroundColor: cardBg,
                  border: `0.7px solid ${cardBorder}`,
                }}
              >
                <SquircleIcon icon="lock" gradient={['#6E6CF6', '#4845D2']} size={36} />
                <div className="min-w-0 flex-1">
                  <div className="text-[13.5px] font-semibold" style={{ color: palette.text }}>
                    {copy.hiddenCodeLabel}
                  </div>
                  <div className="mt-0.5 font-mono text-[13px] tracking-[0.28em]" style={{ color: palette.accent }} dir="ltr">
                    ••••
                  </div>
                </div>
                <ShieldCheck size={18} style={{ color: palette.switchOn }} />
              </div>

              {/* Mute row */}
              <div
                className="mt-2.5 flex items-center justify-between gap-3 rounded-[18px] px-3.5 py-2.5"
                style={{ backgroundColor: cardBg, border: `0.7px solid ${cardBorder}` }}
              >
                <div className="flex items-center gap-2.5">
                  <BellOff size={17} style={{ color: palette.sub }} />
                  <span className="text-[13.5px] font-medium" style={{ color: palette.text }}>
                    {copy.hiddenMute}
                  </span>
                </div>
                <IosSwitch
                  checked={hiddenMute}
                  onColor={palette.switchOn}
                  offColor={palette.switchOff}
                  label={copy.hiddenMute}
                  onToggle={() => setHiddenMute((v) => !v)}
                />
              </div>

              {/* Search */}
              <div className="relative mt-3">
                <Search
                  className="pointer-events-none absolute top-1/2 h-4 w-4 -translate-y-1/2"
                  style={{ color: palette.sub, insetInlineStart: '14px' }}
                  aria-hidden="true"
                />
                <input
                  type="search"
                  value={hiddenSearch}
                  onChange={(e) => setHiddenSearch(e.target.value)}
                  placeholder={copy.hiddenSearch}
                  aria-label={copy.hiddenSearch}
                  className="h-[42px] w-full rounded-[13px] ps-10 pe-4 text-[14px] outline-none"
                  style={{
                    backgroundColor: isDark ? '#18181B' : '#E7E7EC',
                    border: `0.7px solid ${cardBorder}`,
                    color: palette.text,
                  }}
                />
              </div>

              <div className="mt-4 px-1.5 text-[11.5px] font-semibold tracking-wide" style={{ color: palette.sub }}>
                {copy.hiddenSectionHidden}
              </div>
              <div
                className="mt-1.5 overflow-hidden rounded-[18px]"
                style={{ backgroundColor: cardBg, border: `0.7px solid ${cardBorder}` }}
              >
                {hiddenList.length === 0 ? (
                  <div className="px-4 py-3.5 text-center text-[13px]" style={{ color: palette.sub }}>
                    {copy.hiddenEmpty}
                  </div>
                ) : (
                  hiddenList.map((chat, idx) => (
                    <div key={chat.id}>
                      {idx > 0 && <div className="h-[0.7px]" style={{ backgroundColor: subtleDivider, marginInlineStart: '58px' }} />}
                      <div className="flex items-center gap-3 px-3.5 py-2.5">
                        <div className="flex h-[36px] w-[36px] shrink-0 items-center justify-center rounded-full bg-gradient-to-br from-[#6E6CF6] to-[#BF5AF2] text-[13px] font-bold text-white">
                          {chat.name.charAt(0)}
                        </div>
                        <div className="min-w-0 flex-1">
                          <div className="truncate text-[14px] font-semibold" style={{ color: palette.text }}>
                            {chat.name}
                          </div>
                          <div className="truncate text-[11.5px]" style={{ color: palette.sub }} dir="ltr">
                            {chat.handle}
                          </div>
                        </div>
                        <button
                          type="button"
                          onClick={() => setHiddenIds((p) => ({ ...p, [chat.id]: false }))}
                          className="tap-scale inline-flex shrink-0 items-center gap-1 rounded-[10px] px-2.5 py-1.5 text-[12px] font-semibold"
                          style={{ color: palette.accent, backgroundColor: `${palette.accent}1A` }}
                        >
                          <Eye size={13} strokeWidth={2.2} />
                          <span>{copy.hiddenShow}</span>
                        </button>
                      </div>
                    </div>
                  ))
                )}
              </div>

              <div className="mt-4 px-1.5 text-[11.5px] font-semibold tracking-wide" style={{ color: palette.sub }}>
                {copy.hiddenSectionAll}
              </div>
              <div
                className="mt-1.5 overflow-hidden rounded-[18px]"
                style={{ backgroundColor: cardBg, border: `0.7px solid ${cardBorder}` }}
              >
                {visibleList.map((chat, idx) => (
                  <div key={chat.id}>
                    {idx > 0 && <div className="h-[0.7px]" style={{ backgroundColor: subtleDivider, marginInlineStart: '58px' }} />}
                    <div className="flex items-center gap-3 px-3.5 py-2.5">
                      <div
                        className="flex h-[36px] w-[36px] shrink-0 items-center justify-center rounded-full text-[13px] font-bold"
                        style={{ backgroundColor: elevatedBg, color: palette.text }}
                      >
                        {chat.name.charAt(0)}
                      </div>
                      <div className="min-w-0 flex-1">
                        <div className="truncate text-[14px] font-semibold" style={{ color: palette.text }}>
                          {chat.name}
                        </div>
                        <div className="truncate text-[11.5px]" style={{ color: palette.sub }} dir="ltr">
                          {chat.handle}
                        </div>
                      </div>
                      <button
                        type="button"
                        onClick={() => setHiddenIds((p) => ({ ...p, [chat.id]: true }))}
                        className="tap-scale inline-flex shrink-0 items-center gap-1 rounded-[10px] px-2.5 py-1.5 text-[12px] font-semibold"
                        style={{ color: palette.danger, backgroundColor: `${palette.danger}1A` }}
                      >
                        <EyeOff size={13} strokeWidth={2.2} />
                        <span>{copy.hiddenHide}</span>
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            </div>
          )}

          {screen === 'fonts_repo' && (
            <FontsStorePreview
              theme={theme}
              lang={lang}
              onBack={() => onScreenChange('menu')}
              onToast={showToast}
            />
          )}

          {screen === 'themes' && (
            <ThemesStorePreview
              lang={lang}
              activeTheme={activeTheme}
              onSelectTheme={(t) => {
                onSelectTheme?.(t);
                showToast(
                  t.isDefault
                    ? isRtl
                      ? 'تمت استعادة ألوان Instagram الأصلية'
                      : 'Restored original Instagram colors'
                    : isRtl
                      ? `تم تطبيق ${t.nameAr} على Instagram`
                      : `Applied ${t.nameEn} to Instagram`,
                );
              }}
              onBack={() => onScreenChange('menu')}
            />
          )}

          {screen === 'about' && (
            <div className="pt-1">
              <div
                className="flex flex-col items-center rounded-[26px] border border-white/20 px-6 py-8 text-center text-white"
                style={{
                  background: 'linear-gradient(145deg, #1E1F3A 0%, #0A84FF 52%, #7B6BF2 100%)',
                  boxShadow: 'inset 0 1px 0 rgba(255,255,255,0.28), 0 14px 30px -12px rgba(10,132,255,0.45)',
                }}
              >
                <div className="mb-3 flex h-[70px] w-[70px] items-center justify-center rounded-[22px] border border-white/30 bg-white/15 backdrop-blur-md">
                  <svg width="36" height="36" viewBox="0 0 28 28" fill="none" aria-hidden="true">
                    <path
                      d="M19.5 8.5C19.5 6.8 17.5 5.5 14.5 5.5C11.2 5.5 8.8 7 8.8 9.2C8.8 11.4 11 12.4 14.5 13.1C18 13.8 20.2 14.9 20.2 17.5C20.2 20.2 17.6 22 14 22C10.5 22 8.2 20.4 8 18.2"
                      stroke="white"
                      strokeWidth="2.8"
                      strokeLinecap="round"
                    />
                  </svg>
                </div>
                <div className="text-[28px] font-bold leading-tight tracking-[-0.02em]">SAFSATA</div>
                <div className="mt-1 text-[13.5px] text-white/85">{copy.aboutTagline}</div>
              </div>

              <div
                className="mt-4 rounded-[22px] p-4"
                style={{
                  background: isDark
                    ? 'linear-gradient(145deg, #0D1E33 0%, #0A2540 58%, #0E3459 100%)'
                    : 'linear-gradient(145deg, #E8F4FD 0%, #DCEEFF 100%)',
                  border: isDark
                    ? '1px solid rgba(56,189,248,0.32)'
                    : '1px solid rgba(0,136,204,0.24)',
                  boxShadow: isDark
                    ? 'inset 0 1px 0 rgba(255,255,255,0.08), 0 12px 26px -14px rgba(14,165,233,0.48)'
                    : '0 6px 18px -12px rgba(0,136,204,0.35)',
                }}
              >
                <div className="flex items-center gap-3.5">
                  <div className="flex h-[46px] w-[46px] shrink-0 items-center justify-center rounded-full bg-gradient-to-b from-[#37BBFE] to-[#007DBB] text-white shadow-[0_6px_14px_-4px_rgba(0,136,204,0.7)]">
                    <Send size={21} strokeWidth={2.2} />
                  </div>
                  <div className="min-w-0 flex-1 text-start">
                    <div
                      className="truncate text-[15.5px] font-bold leading-tight"
                      style={{ color: isDark ? '#FFFFFF' : '#0B2545' }}
                    >
                      {copy.tgTitle}
                    </div>
                    <div
                      className="mt-0.5 text-[12.5px] font-medium"
                      style={{ color: isDark ? '#58C4FF' : '#0077B6' }}
                      dir="ltr"
                    >
                      {TELEGRAM_HANDLE}
                    </div>
                  </div>
                </div>
                <a
                  href={TELEGRAM_URL}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="tap-scale mt-3.5 flex w-full items-center justify-center gap-2 rounded-[14px] px-4 py-2.5 text-[13.5px] font-bold text-white transition-opacity hover:opacity-95"
                  style={{
                    background: 'linear-gradient(90deg, #0088CC 0%, #2AABEE 100%)',
                    boxShadow: '0 6px 16px -6px rgba(42,171,238,0.65)',
                  }}
                >
                  <Send size={15} strokeWidth={2.3} />
                  <span>{copy.tgJoin}</span>
                </a>
              </div>

              <a
                href={INSTAGRAM_URL}
                target="_blank"
                rel="noopener noreferrer"
                className="tap-scale mt-4 block rounded-[22px] p-4 transition-opacity hover:opacity-95"
                style={{
                  background: isDark
                    ? 'linear-gradient(145deg, #231326 0%, #1B1022 58%, #140D1B 100%)'
                    : 'linear-gradient(145deg, #FFF1F6 0%, #F7E9FF 100%)',
                  border: isDark
                    ? '1px solid rgba(221,42,123,0.34)'
                    : '1px solid rgba(193,53,132,0.24)',
                  boxShadow: isDark
                    ? 'inset 0 1px 0 rgba(255,255,255,0.08), 0 12px 26px -14px rgba(221,42,123,0.48)'
                    : '0 6px 18px -12px rgba(193,53,132,0.3)',
                }}
              >
                <div className="flex items-center gap-3.5">
                  <div
                    className="flex h-[46px] w-[46px] shrink-0 items-center justify-center rounded-[14px] text-white shadow-[0_6px_14px_-4px_rgba(221,42,123,0.7)]"
                    style={{
                      background: 'radial-gradient(circle at 30% 107%, #feda77 0%, #f58529 25%, #dd2a7b 50%, #8134af 75%, #515bd4 100%)',
                    }}
                  >
                    <svg width="23" height="23" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.1" aria-hidden="true">
                      <rect x="3.5" y="3.5" width="17" height="17" rx="5" />
                      <circle cx="12" cy="12" r="3.8" />
                      <circle cx="17.2" cy="6.8" r="1" fill="currentColor" stroke="none" />
                    </svg>
                  </div>
                  <div className="min-w-0 flex-1 text-start">
                    <div
                      className="truncate text-[15.5px] font-bold leading-tight"
                      style={{ color: isDark ? '#FFFFFF' : '#2B1126' }}
                    >
                      {copy.igTitle}
                    </div>
                    <div
                      className="mt-0.5 text-[12.5px] font-medium"
                      style={{ color: isDark ? '#FF8BB3' : '#B02266' }}
                      dir="ltr"
                    >
                      {INSTAGRAM_HANDLE}
                    </div>
                  </div>
                </div>
                <div
                  className="mt-2.5 text-start text-[12.5px]"
                  style={{ color: isDark ? '#D9C0CE' : '#6B4157' }}
                >
                  {copy.igDesc}
                </div>
                <div
                  className="mt-3.5 flex w-full items-center justify-center gap-2 rounded-[14px] px-4 py-2.5 text-[13.5px] font-bold text-white"
                  style={{
                    background: 'linear-gradient(90deg, #F58529 0%, #DD2A7B 52%, #8134AF 100%)',
                    boxShadow: '0 6px 16px -6px rgba(221,42,123,0.65)',
                  }}
                >
                  <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" aria-hidden="true">
                    <rect x="3.5" y="3.5" width="17" height="17" rx="5" />
                    <circle cx="12" cy="12" r="3.8" />
                    <circle cx="17.2" cy="6.8" r="1" fill="currentColor" stroke="none" />
                  </svg>
                  <span>{copy.igJoin}</span>
                </div>
              </a>

              <div className="mt-6 text-center text-[15px] font-semibold text-[#A78BFA]" dir="rtl">
                {copy.salawat}
              </div>
            </div>
          )}

          {screen === 'components' && (
            <div className="space-y-3.5 pt-1">
              <button
                type="button"
                onClick={() => onScreenChange('menu')}
                className="tap-scale flex items-center gap-1 text-[15px] font-semibold"
                style={{ color: palette.accent }}
              >
                <BackIcon size={20} strokeWidth={2.2} />
                <span>{copy.back}</span>
              </button>
              <h2 className="text-[21px] font-bold tracking-[-0.01em]" style={{ color: palette.text }}>
                {copy.compTitle}
              </h2>

              <div
                className="space-y-2.5 rounded-[20px] p-4"
                style={{ backgroundColor: cardBg, border: `0.7px solid ${cardBorder}` }}
              >
                <div className="text-[12px] font-semibold" style={{ color: palette.sub }}>
                  {copy.compButtons}
                </div>
                <button
                  type="button"
                  onClick={() => showToast(copy.compPrimaryBtn)}
                  className="tap-scale flex h-[46px] w-full items-center justify-center gap-2 rounded-[14px] text-[14.5px] font-semibold text-white"
                  style={{
                    background: `linear-gradient(180deg, ${palette.accent} 0%, ${isDark ? '#006EE6' : '#0062CC'} 100%)`,
                    boxShadow: `inset 0 1px 0 rgba(255,255,255,0.28), 0 6px 16px -6px ${palette.accent}99`,
                  }}
                >
                  <ShieldCheck size={17} strokeWidth={2.2} />
                  <span>{copy.compPrimaryBtn}</span>
                </button>
                <div className="grid grid-cols-2 gap-2">
                  <button
                    type="button"
                    onClick={() => showToast(copy.compSecondaryBtn)}
                    className="tap-scale flex h-[42px] items-center justify-center gap-1.5 rounded-[13px] text-[13px] font-semibold"
                    style={{
                      backgroundColor: elevatedBg,
                      color: palette.text,
                      border: `0.7px solid ${cardBorder}`,
                    }}
                  >
                    <RotateCcw size={14} strokeWidth={2.2} />
                    <span>{copy.compSecondaryBtn}</span>
                  </button>
                  <button
                    type="button"
                    onClick={() => showToast(copy.compDangerBtn)}
                    className="tap-scale flex h-[42px] items-center justify-center gap-1.5 rounded-[13px] text-[13px] font-semibold"
                    style={{
                      backgroundColor: `${palette.danger}1C`,
                      color: palette.danger,
                    }}
                  >
                    <Trash2 size={14} strokeWidth={2.2} />
                    <span>{copy.compDangerBtn}</span>
                  </button>
                </div>
              </div>

              <div
                className="flex items-center gap-3.5 rounded-[20px] p-3.5"
                style={{ backgroundColor: cardBg, border: `0.7px solid ${cardBorder}` }}
              >
                <SquircleIcon icon="palette" gradient={['#B066E8', '#833AC2']} size={38} />
                <div className="min-w-0 flex-1">
                  <div className="text-[14.5px] font-semibold" style={{ color: palette.text }}>
                    {copy.compCardTitle}
                  </div>
                  <div className="text-[11.5px]" style={{ color: palette.sub }}>
                    {copy.compCardSub}
                  </div>
                </div>
                <IosSwitch
                  checked={compSwitchOn}
                  onColor={palette.switchOn}
                  offColor={palette.switchOff}
                  label={copy.compCardTitle}
                  onToggle={() => setCompSwitchOn((v) => !v)}
                />
              </div>

              {/* Icon style showcase */}
              <div
                className="rounded-[20px] p-4"
                style={{ backgroundColor: cardBg, border: `0.7px solid ${cardBorder}` }}
              >
                <div className="mb-3 flex items-center justify-between text-[12px] font-semibold" style={{ color: palette.sub }}>
                  <span>{lang === 'ar' ? 'مجموعة الأيقونات الجديدة' : 'Refined Icon System'}</span>
                  <SlidersHorizontal size={14} />
                </div>
                <div className="flex items-center justify-between gap-2">
                  <SquircleIcon icon="ghost" gradient={['#7B6BF2', '#5242CC']} size={40} />
                  <SquircleIcon icon="shield" gradient={['#34C779', '#1D9A58']} size={40} />
                  <SquircleIcon icon="download" gradient={['#3B9EFF', '#006EE6']} size={40} />
                  <SquircleIcon icon="lock" gradient={['#E05279', '#B92F57']} size={40} />
                  <SquircleIcon icon="palette" gradient={['#B066E8', '#833AC2']} size={40} />
                  <SquircleIcon icon="at" gradient={['#F5A524', '#CC7A00']} size={40} />
                </div>
              </div>

              <div
                className="space-y-2 rounded-[20px] p-4"
                style={{ backgroundColor: cardBg, border: `0.7px solid ${cardBorder}` }}
              >
                <div className="text-[12px] font-semibold" style={{ color: palette.sub }}>
                  {copy.compProgress}
                </div>
                <div className="h-[7px] w-full overflow-hidden rounded-full" style={{ backgroundColor: elevatedBg }}>
                  <div
                    className="h-full w-[72%] rounded-full"
                    style={{ background: `linear-gradient(90deg, ${palette.accent}, #7B6BF2)` }}
                  />
                </div>
              </div>
            </div>
          )}
        </div>

        {/* Transient Android-style toast */}
        {compToast && (
          <div
            role="status"
            className="pointer-events-none absolute right-6 bottom-[82px] left-6 rounded-full px-4 py-2 text-center text-[13px] font-medium shadow-lg"
            style={{
              backgroundColor: isDark ? '#2C2C2E' : '#1C1C1E',
              color: '#FFFFFF',
            }}
          >
            {compToast}
          </div>
        )}

        {/* Frosted floating bottom dock */}
        <nav
          aria-label={lang === 'ar' ? 'تنقل سريع داخل التطبيق' : 'In-app quick navigation'}
          className="absolute inset-x-3 bottom-3.5 z-20 grid grid-cols-4 items-center rounded-[22px] px-1.5 py-1.5 backdrop-blur-xl"
          style={{
            backgroundColor: isDark ? 'rgba(28,28,32,0.84)' : 'rgba(255,255,255,0.86)',
            border: `0.7px solid ${isDark ? 'rgba(255,255,255,0.12)' : 'rgba(0,0,0,0.08)'}`,
            boxShadow: isDark
              ? '0 10px 28px rgba(0,0,0,0.55)'
              : '0 8px 24px rgba(0,0,0,0.12)',
          }}
        >
          {dockItems.map(({ id, label, Icon }) => {
            const active = screen === id;
            return (
              <button
                key={id}
                type="button"
                onClick={() => navigateDock(id)}
                aria-current={active ? 'page' : undefined}
                className="tap-scale flex flex-col items-center justify-center gap-0.5 rounded-[16px] py-1.5 transition-colors"
                style={{
                  color: active ? palette.accent : palette.sub,
                  backgroundColor: active ? `${palette.accent}18` : 'transparent',
                }}
              >
                <Icon size={18} strokeWidth={active ? 2.3 : 1.9} />
                <span className="text-[10.5px] font-semibold leading-tight">{label}</span>
              </button>
            );
          })}
        </nav>

        {/* Home indicator */}
        <div className="pointer-events-none absolute right-0 bottom-[3px] left-0 flex h-[8px] items-center justify-center">
          <div
            className="h-[3.5px] w-[116px] rounded-full opacity-25"
            style={{ backgroundColor: palette.text }}
            aria-hidden="true"
          />
        </div>
      </div>
    </div>
  );
}
