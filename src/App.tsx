import {
  FileArchive,
  Info,
  Languages,
  Layers,
  LayoutGrid,
  Lock,
  MessageSquareWarning,
  Moon,
  Palette,
  Sun,
  Type,
} from 'lucide-react';
import { useState } from 'react';
import { CsrcExtractor } from './components/CsrcExtractor';
import { PaletteInspector } from './components/PaletteInspector';
import { PhonePreview } from './components/PhonePreview';
import type { PreviewLang, PreviewScreen, PreviewTheme } from './data/safsataData';
import {
  getSafsataTheme,
  SAFSATA_THEME_STORAGE_KEY,
  type SafsataThemeSpec,
} from './data/safsataThemes';

const SCREEN_OPTIONS: {
  id: PreviewScreen;
  ar: string;
  en: string;
  Icon: typeof LayoutGrid;
}[] = [
  { id: 'menu', ar: 'الرئيسية', en: 'Home', Icon: LayoutGrid },
  { id: 'themes', ar: 'السمات', en: 'Themes', Icon: Palette },
  { id: 'fonts_repo', ar: 'الخطوط والإيموجي', en: 'Fonts Store', Icon: Type },
  { id: 'dm_history', ar: 'المحذوفة', en: 'DM History', Icon: MessageSquareWarning },
  { id: 'hidden_chats', ar: 'المخفية', en: 'Hidden', Icon: Lock },
  { id: 'about', ar: 'حول التطبيق', en: 'About', Icon: Info },
  { id: 'components', ar: 'الأزرار والأيقونات', en: 'Buttons & Icons', Icon: Layers },
];

export default function App() {
  const [viewMode, setViewMode] = useState<'preview' | 'csrc'>('csrc');
  const [theme, setTheme] = useState<PreviewTheme>('dark');
  const [lang, setLang] = useState<PreviewLang>('ar');
  const [screen, setScreen] = useState<PreviewScreen>('menu');
  const [activeThemeId, setActiveThemeId] = useState<string>(() => {
    try {
      return window.localStorage.getItem(SAFSATA_THEME_STORAGE_KEY) || 'default';
    } catch {
      return 'default';
    }
  });
  const activeTheme = getSafsataTheme(activeThemeId);

  const handleSelectTheme = (next: SafsataThemeSpec) => {
    setActiveThemeId(next.id);
    try {
      window.localStorage.setItem(SAFSATA_THEME_STORAGE_KEY, next.id);
    } catch {
      // ignore storage errors
    }
  };

  const isAr = lang === 'ar';

  return (
    <div dir={isAr ? 'rtl' : 'ltr'} className="min-h-screen bg-[#0B0B0F] text-white">
      {/* Clean single-row top bar */}
      <header className="border-b border-white/[0.08] bg-[#0B0B0F]/95 backdrop-blur-md">
        <div className="mx-auto flex max-w-6xl items-center justify-between gap-8 px-6 py-4">
          <a
            href="#preview"
            className="shrink-0 whitespace-nowrap text-lg font-bold tracking-tight text-white"
          >
            SAFSATA
          </a>

          <nav className="hidden items-center gap-6 text-sm font-medium text-zinc-400 md:flex">
            {SCREEN_OPTIONS.slice(0, 4).map((opt) => (
              <button
                key={opt.id}
                type="button"
                onClick={() => setScreen(opt.id)}
                className={`shrink-0 whitespace-nowrap transition-colors hover:text-white ${
                  screen === opt.id ? 'text-white underline decoration-[#0A84FF] decoration-2 underline-offset-8' : ''
                }`}
              >
                {isAr ? opt.ar : opt.en}
              </button>
            ))}
          </nav>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => setViewMode(viewMode === 'csrc' ? 'preview' : 'csrc')}
              className="inline-flex shrink-0 items-center gap-1.5 whitespace-nowrap rounded-lg bg-[#0A84FF] px-3.5 py-2 text-xs font-semibold text-white transition-opacity hover:opacity-90"
            >
              <FileArchive className="h-3.5 w-3.5" />
              {viewMode === 'csrc'
                ? isAr
                  ? 'معاينة التطبيق'
                  : 'App Preview'
                : isAr
                  ? 'استخراج csrc'
                  : 'csrc Extractor'}
            </button>
            <a
              href="https://github.com/howa870/sanestxf/tree/main/SAFSATA"
              target="_blank"
              rel="noopener noreferrer"
              className="hidden shrink-0 whitespace-nowrap rounded-lg bg-white px-4 py-2 text-xs font-semibold text-black transition-opacity hover:opacity-90 sm:inline-block"
            >
              {isAr ? 'فتح GitHub' : 'Open GitHub'}
            </a>
          </div>
        </div>
      </header>

      {/* Main workspace */}
      <main id="preview" className="mx-auto max-w-6xl px-5 py-6 lg:px-6 lg:py-7">
        {viewMode === 'csrc' ? (
          <CsrcExtractor lang={lang} />
        ) : (
        <div className="grid items-start gap-8 lg:grid-cols-[minmax(0,1fr)_410px] lg:gap-10">
          {/* Controls & Palette column */}
          <div className="space-y-5">
            <div>
              <h1 className="text-balance text-2xl font-bold leading-tight text-white sm:text-3xl">
                {isAr
                  ? 'معاينة التصميم المطوّر لـ SAFSATA'
                  : 'Upgraded SAFSATA UI Preview'}
              </h1>
              <p className="mt-2 max-w-[62ch] text-sm leading-relaxed text-zinc-400">
                {isAr
                  ? 'ترتيب أزرار احترافي مع لوحة وصول سريع (2×2)، وتصنيف الأقسام في 3 مجموعات واضحة، وشريط تنقل سفلي عائم، وأيقونات خطية مصقولة بأسلوب iOS.'
                  : 'Refined button hierarchy with a 2×2 Quick Controls grid, 3 organized category groups, a frosted bottom dock, and crisp iOS-inspired icon badges.'}
              </p>
            </div>

            {/* Interactive Controls */}
            <section
              aria-label={isAr ? 'خيارات المعاينة' : 'Preview controls'}
              className="space-y-4 rounded-2xl border border-white/10 bg-[#141418] p-5"
            >
              {/* Theme & Language row */}
              <div className="grid gap-4 sm:grid-cols-2">
                <div>
                  <div className="mb-2 text-xs font-medium text-zinc-400">
                    {isAr ? 'المظهر' : 'Theme'}
                  </div>
                  <div className="grid grid-cols-2 gap-1 rounded-xl bg-[#0B0B0F] p-1">
                    <button
                      type="button"
                      onClick={() => setTheme('dark')}
                      aria-pressed={theme === 'dark'}
                      className={`inline-flex items-center justify-center gap-1.5 whitespace-nowrap rounded-lg px-3 py-2 text-xs font-semibold transition-colors ${
                        theme === 'dark' ? 'border border-white/10 bg-[#2C2C2E] text-white' : 'text-zinc-400 hover:text-white'
                      }`}
                    >
                      <Moon className="h-3.5 w-3.5" />
                      {isAr ? 'داكن' : 'Dark'}
                    </button>
                    <button
                      type="button"
                      onClick={() => setTheme('light')}
                      aria-pressed={theme === 'light'}
                      className={`inline-flex items-center justify-center gap-1.5 whitespace-nowrap rounded-lg px-3 py-2 text-xs font-semibold transition-colors ${
                        theme === 'light' ? 'bg-white text-black' : 'text-zinc-400 hover:text-white'
                      }`}
                    >
                      <Sun className="h-3.5 w-3.5" />
                      {isAr ? 'فاتح' : 'Light'}
                    </button>
                  </div>
                </div>

                <div>
                  <div className="mb-2 text-xs font-medium text-zinc-400">
                    {isAr ? 'اللغة والاتجاه' : 'Language & Direction'}
                  </div>
                  <div className="grid grid-cols-2 gap-1 rounded-xl bg-[#0B0B0F] p-1">
                    <button
                      type="button"
                      onClick={() => setLang('ar')}
                      aria-pressed={lang === 'ar'}
                      className={`inline-flex items-center justify-center gap-1.5 whitespace-nowrap rounded-lg px-3 py-2 text-xs font-semibold transition-colors ${
                        lang === 'ar' ? 'bg-[#0A84FF] text-white' : 'text-zinc-400 hover:text-white'
                      }`}
                    >
                      <Languages className="h-3.5 w-3.5" />
                      العربية RTL
                    </button>
                    <button
                      type="button"
                      onClick={() => setLang('en')}
                      aria-pressed={lang === 'en'}
                      className={`inline-flex items-center justify-center gap-1.5 whitespace-nowrap rounded-lg px-3 py-2 text-xs font-semibold transition-colors ${
                        lang === 'en' ? 'bg-[#0A84FF] text-white' : 'text-zinc-400 hover:text-white'
                      }`}
                    >
                      <Languages className="h-3.5 w-3.5" />
                      English LTR
                    </button>
                  </div>
                </div>
              </div>

              {/* Screen selector */}
              <div>
                <div className="mb-2 text-xs font-medium text-zinc-400">
                  {isAr ? 'الشاشة المعروضة' : 'Active Screen'}
                </div>
                <div className="flex flex-wrap gap-1.5 rounded-xl bg-[#0B0B0F] p-1.5">
                  {SCREEN_OPTIONS.map(({ id, ar, en, Icon }) => {
                    const active = screen === id;
                    return (
                      <button
                        key={id}
                        type="button"
                        onClick={() => setScreen(id)}
                        aria-pressed={active}
                        className={`inline-flex items-center gap-1.5 whitespace-nowrap rounded-lg px-3 py-2 text-xs font-semibold transition-colors ${
                          active
                            ? 'border border-white/10 bg-[#2C2C2E] text-white'
                            : 'text-zinc-400 hover:text-white'
                        }`}
                      >
                        <Icon className="h-3.5 w-3.5" />
                        {isAr ? ar : en}
                      </button>
                    );
                  })}
                </div>
              </div>
            </section>

            {/* Real color tokens inspector */}
            <PaletteInspector theme={theme} lang={lang} />

            {/* Quiet honest footer note */}
            <p className="text-xs leading-relaxed text-zinc-500">
              {isAr
                ? 'تم تطبيق هوية SAFSATA وروابط Telegram (@llllllz0) وInstagram (@_eufx) في كل من المعاينة الحية وملفات المشروع الفعلية داخل SAFSATA/.'
                : 'The SAFSATA rebrand, Telegram (@llllllz0), and Instagram (@_eufx) cards are applied in both the live preview and the actual SAFSATA/ Android project files.'}
            </p>
          </div>

          {/* Interactive phone frame */}
          <div className="flex justify-center lg:sticky lg:top-6">
            <PhonePreview
              theme={theme}
              lang={lang}
              screen={screen}
              onScreenChange={setScreen}
              activeTheme={activeTheme}
              onSelectTheme={handleSelectTheme}
            />
          </div>
        </div>
        )}
      </main>
    </div>
  );
}
