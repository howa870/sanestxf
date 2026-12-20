export type PreviewLang = 'ar' | 'en';
export type PreviewTheme = 'dark' | 'light';
export type PreviewScreen = 'menu' | 'dm_history' | 'hidden_chats' | 'fonts_repo' | 'themes' | 'about' | 'components';

export type IconKey =
  | 'ghost'
  | 'shield'
  | 'badge'
  | 'play'
  | 'note'
  | 'chat'
  | 'history'
  | 'trace'
  | 'touch'
  | 'save'
  | 'search'
  | 'bug'
  | 'font'
  | 'emoji'
  | 'reset'
  | 'mic'
  | 'call'
  | 'download'
  | 'eye_off'
  | 'grid'
  | 'chart'
  | 'palette'
  | 'film'
  | 'map'
  | 'tune'
  | 'gear'
  | 'translate'
  | 'info'
  | 'lock'
  | 'bell'
  | 'bookmark'
  | 'at'
  | 'quality'
  | 'pause'
  | 'calendar'
  | 'hash'
  | 'slash';

export interface PreviewRow {
  id: string;
  kind: 'toggle' | 'action';
  icon: IconKey;
  gradient: [string, string];
  title: { ar: string; en: string };
  desc?: { ar: string; en: string };
  defaultOn?: boolean;
  targetScreen?: PreviewScreen;
}

export type SectionGroupId = 'core' | 'experience' | 'system';

export interface PreviewSection {
  id: string;
  group: SectionGroupId;
  icon: IconKey;
  gradient: [string, string];
  title: { ar: string; en: string };
  subtitle: { ar: string; en: string };
  rows: PreviewRow[];
}

export const SECTION_GROUPS: { id: SectionGroupId; label: { ar: string; en: string } }[] = [
  { id: 'core', label: { ar: 'الأساسيات', en: 'Core' } },
  { id: 'experience', label: { ar: 'التخصيص والمحتوى', en: 'Experience' } },
  { id: 'system', label: { ar: 'النظام والأدوات', en: 'System' } },
];

export interface ColorToken {
  name: string;
  label: { ar: string; en: string };
  dark: string;
  light: string;
}

export const COLOR_TOKENS: ColorToken[] = [
  { name: 'ifl_background_color', label: { ar: 'الخلفية الأساسية', en: 'Canvas Background' }, dark: '#000000', light: '#F2F2F7' },
  { name: 'ifl_tile_color', label: { ar: 'سطح البطاقات', en: 'Card Surface' }, dark: '#1C1C1E', light: '#FFFFFF' },
  { name: 'ifl_surface_elevated', label: { ar: 'سطح ثانوي / حقل بحث', en: 'Elevated / Input' }, dark: '#2C2C2E', light: '#EFEFF4' },
  { name: 'ifl_divider', label: { ar: 'خط فاصل رفيع', en: 'Hairline Divider' }, dark: '#38383A', light: '#C6C6C8' },
  { name: 'ifl_accent', label: { ar: 'اللون الرئيسي (أزرار)', en: 'Primary Accent' }, dark: '#0A84FF', light: '#007AFF' },
  { name: 'ifl_sub_line', label: { ar: 'النص الثانوي', en: 'Secondary Label' }, dark: '#98989F', light: '#6C6C70' },
  { name: 'ifl_success', label: { ar: 'مفتاح مفعّل', en: 'Switch Active' }, dark: '#30D158', light: '#34C759' },
  { name: 'ifl_danger', label: { ar: 'إجراء حذف / إخفاء', en: 'Destructive Action' }, dark: '#FF453A', light: '#FF3B30' },
];

export const UI_COPY = {
  ar: {
    searchPlaceholder: 'ابحث في الإعدادات…',
    noResults: 'لا توجد نتائج',
    back: 'رجوع',
    salawat: 'اللَّهُمَّ صَلِّ عَلَى مُحَمَّدٍ وَآلِ مُحَمَّد',
    versionText: 'v454 · Instagram 371.0',
    quickLabel: 'وصول سريع',
    on: 'مفعّل',
    off: 'متوقف',
    maskedHint: '••••',
    navHome: 'الرئيسية',
    navDm: 'المحذوفة',
    navHidden: 'المخفية',
    navAbout: 'حول',
    dmTitle: 'الرسائل المحذوفة والمعدّلة',
    dmAll: 'الكل',
    dmDeleted: 'المحذوفة',
    dmEdited: 'المعدّلة',
    dmClear: 'مسح',
    dmEmpty: 'لا شيء بعد. تُلاحظ الرسائل أثناء تشغيل إنستغرام، فافتح محادثاتك مرة لتُخزَّن.',
    dmTagDeleted: 'محذوفة',
    dmTagEdited: 'معدّلة',
    dmSent: 'أُرسلت',
    dmBefore: 'قبل',
    dmAfter: 'بعد',
    hiddenTitle: 'المحادثات المخفية',
    hiddenCodeLabel: 'الرمز السري محمي',
    hiddenMute: 'كتم الإشعارات تماماً',
    hiddenSearch: 'بحث بالمحادثات',
    hiddenSectionHidden: 'المحادثات المخفية',
    hiddenSectionAll: 'كل المحادثات',
    hiddenShow: 'إظهار',
    hiddenHide: 'إخفاء',
    hiddenEmpty: 'لا توجد محادثات مخفية',
    aboutFind: 'تابعنا',
    aboutTagline: 'شيء مرتب، من الإبداع.',
    tgTitle: 'قناة Telegram الرسمية',
    tgJoin: 'انضم إلى قناتنا على Telegram',
    igTitle: 'Instagram',
    igDesc: 'تواصل وتابع حسابنا الرسمي على Instagram',
    igJoin: 'تابعنا على Instagram',
    compTitle: 'نظام الأزرار والمكونات',
    compButtons: 'الأزرار الرئيسية والثانوية',
    compPrimaryBtn: 'تطبيق الإعدادات',
    compSecondaryBtn: 'إعادة الضبط',
    compDangerBtn: 'مسح السجل المؤقت',
    compInput: 'حقل الإدخال',
    compInputHint: 'ابحث أو اكتب القيمة…',
    compProgress: 'مؤشر التقدم',
    compCardTitle: 'بطاقة إعداد قياسية',
    compCardSub: 'أيقونة مصقولة وتفاعل ضغط ناعم',
  },
  en: {
    searchPlaceholder: 'Search settings…',
    noResults: 'Nothing matches',
    back: 'Back',
    salawat: 'اللَّهُمَّ صَلِّ عَلَى مُحَمَّدٍ وَآلِ مُحَمَّد',
    versionText: 'v454 · Instagram 371.0',
    quickLabel: 'Quick Controls',
    on: 'On',
    off: 'Off',
    maskedHint: '••••',
    navHome: 'Home',
    navDm: 'Deleted',
    navHidden: 'Hidden',
    navAbout: 'About',
    dmTitle: 'Deleted and edited messages',
    dmAll: 'All',
    dmDeleted: 'Deleted',
    dmEdited: 'Edited',
    dmClear: 'Clear',
    dmEmpty: 'Nothing yet. Messages are noticed while Instagram is running; open your chats once so they are stored.',
    dmTagDeleted: 'DELETED',
    dmTagEdited: 'EDITED',
    dmSent: 'Sent',
    dmBefore: 'Before',
    dmAfter: 'After',
    hiddenTitle: 'Hidden chats',
    hiddenCodeLabel: 'Secret code protected',
    hiddenMute: 'Mute notifications completely',
    hiddenSearch: 'Search chats',
    hiddenSectionHidden: 'Hidden',
    hiddenSectionAll: 'All chats',
    hiddenShow: 'Show',
    hiddenHide: 'Hide',
    hiddenEmpty: 'No hidden chats',
    aboutFind: 'Find us',
    aboutTagline: 'Something tidy, from creativity.',
    tgTitle: 'Official Telegram Channel',
    tgJoin: 'Join our Telegram Channel',
    igTitle: 'Instagram',
    igDesc: 'Follow our official Instagram account',
    igJoin: 'Follow on Instagram',
    compTitle: 'Buttons & Components',
    compButtons: 'Primary, Secondary & Destructive',
    compPrimaryBtn: 'Apply Settings',
    compSecondaryBtn: 'Reset Defaults',
    compDangerBtn: 'Clear Temp Log',
    compInput: 'Input Field',
    compInputHint: 'Search or enter value…',
    compProgress: 'Progress Bar',
    compCardTitle: 'Standard Setting Row',
    compCardSub: 'Refined icon badge with tactile press',
  },
} as const;

export const TELEGRAM_HANDLE = '@llllllz0';
export const TELEGRAM_URL = 'https://t.me/llllllz0';
export const INSTAGRAM_HANDLE = '@_eufx';
export const INSTAGRAM_URL = 'https://www.instagram.com/_eufx?jplx=YTB5NXE2bGppMmQ=';

export const SAFSATA_SECTIONS: PreviewSection[] = [
  {
    id: 'privacy',
    group: 'core',
    icon: 'shield',
    gradient: ['#6E6CF6', '#4845D2'],
    title: { ar: 'الخصوصية', en: 'Privacy' },
    subtitle: { ar: 'الشبح، إخفاء المشاهدة، درع اللقطة', en: 'Ghost, seen receipt, screenshot shield' },
    rows: [
      { id: 'ghost', kind: 'toggle', icon: 'ghost', gradient: ['#7B6BF2', '#5242CC'], title: { ar: 'وضع الشبح', en: 'Ghost mode' }, desc: { ar: 'شاهد القصص دون أن يظهر اسمك', en: 'View stories without being listed' }, defaultOn: true },
      { id: 'seen', kind: 'toggle', icon: 'eye_off', gradient: ['#5E81F4', '#3957D6'], title: { ar: 'إخفاء تمت المشاهدة', en: 'Hide Seen' }, desc: { ar: 'فتح المحادثة لا يظهر كمشاهدة', en: 'Opening a chat does not mark it as seen' }, defaultOn: true },
      { id: 'typing', kind: 'toggle', icon: 'chat', gradient: ['#EC5B8A', '#C83768'], title: { ar: 'إخفاء جارٍ الكتابة', en: 'Hide typing' }, desc: { ar: 'لا يرى الطرف الآخر أنك تكتب', en: 'Others do not see that you are typing' }, defaultOn: false },
      { id: 'shield', kind: 'toggle', icon: 'shield', gradient: ['#34C779', '#1D9A58'], title: { ar: 'درع لقطة الشاشة', en: 'Screenshot shield' }, desc: { ar: 'لا تُرسل تنبيهات عند أخذ لقطة', en: 'No screenshot alerts are sent' }, defaultOn: true },
      { id: 'viewonce', kind: 'toggle', icon: 'bookmark', gradient: ['#8A63D2', '#643FAD'], title: { ar: 'إبقاء الصور والبصمات الذاتية', en: 'Keep view-once media' }, desc: { ar: 'ما يصلك يبقى قابلاً لإعادة الفتح والحفظ', en: 'Photos and voice notes stay replayable' }, defaultOn: false },
      { id: 'badge', kind: 'toggle', icon: 'badge', gradient: ['#2D9CFF', '#006EE6'], title: { ar: 'علامة التوثيق على حسابي', en: 'Verified badge on my account' }, desc: { ar: 'تظهر العلامة الزرقاء على حسابك محلياً فقط', en: 'Shows the blue badge locally only' }, defaultOn: false },
    ],
  },
  {
    id: 'messages',
    group: 'core',
    icon: 'chat',
    gradient: ['#26B5E8', '#0D86B8'],
    title: { ar: 'الرسائل', en: 'Messages' },
    subtitle: { ar: 'المخفية، المحذوفة، الأرشيف والتنبيهات', en: 'Hidden chats, deleted log, alerts' },
    rows: [
      { id: 'hidden_chats', kind: 'action', icon: 'lock', gradient: ['#E05279', '#B92F57'], title: { ar: 'المحادثات المخفية', en: 'Hidden chats' }, desc: { ar: 'الرمز السري، الإشعارات، إلغاء الإخفاء', en: 'Secret code, notifications, unhide' }, targetScreen: 'hidden_chats' },
      { id: 'archive', kind: 'action', icon: 'save', gradient: ['#566CD6', '#3B4DA8'], title: { ar: 'أرشيف SAFSATA', en: 'SAFSATA archive' }, desc: { ar: 'سجل التحميلات والرسائل المحذوفة وبيانات الحسابات', en: 'Downloads log, deleted messages & data' } },
      { id: 'dm_history', kind: 'action', icon: 'history', gradient: ['#F05D6C', '#C93849'], title: { ar: 'الرسائل المحذوفة والمعدّلة', en: 'Deleted and edited messages' }, targetScreen: 'dm_history' },
      { id: 'dmsave', kind: 'toggle', icon: 'chat', gradient: ['#26B5E8', '#0D86B8'], title: { ar: 'الاحتفاظ بالرسائل المحذوفة', en: 'Keep deleted messages' }, desc: { ar: 'المحذوفة والمعدلة، تُحفظ على هذا الهاتف فقط', en: 'Stored on this phone only' }, defaultOn: true },
      { id: 'dmalerts', kind: 'toggle', icon: 'bell', gradient: ['#3B9EFF', '#1570EF'], title: { ar: 'إشعار الرسائل المحذوفة والمعدّلة', en: 'Deleted/edited message alerts' }, desc: { ar: 'إشعار عند حذف أو تعديل رسالة', en: 'Alert when someone deletes or edits' }, defaultOn: true },
      { id: 'dm_media', kind: 'toggle', icon: 'download', gradient: ['#1FB6C9', '#0E8A9B'], title: { ar: 'حفظ وسائط الرسائل المحذوفة', en: 'Keep media of deleted messages' }, desc: { ar: 'نسخة محلية من الصور والفيديوهات والبصمات', en: 'Keeps a copy in gallery' }, defaultOn: false },
      { id: 'dm_dates', kind: 'toggle', icon: 'calendar', gradient: ['#6E6CF6', '#4845D2'], title: { ar: 'التاريخ الكامل في المحادثات', en: 'Full dates in chats' }, desc: { ar: 'تظهر الأوقات مع التاريخ الكامل', en: 'Message times show the date' }, defaultOn: false },
      { id: 'visits', kind: 'toggle', icon: 'map', gradient: ['#F5963E', '#D46B15'], title: { ar: 'سجل الزيارات والبحث', en: 'Visits and searches log' }, desc: { ar: 'يحفظ الحسابات وما تكتبه في البحث داخل الأرشيف', en: 'Saves visited profiles & queries' }, defaultOn: false },
    ],
  },
  {
    id: 'media',
    group: 'core',
    icon: 'download',
    gradient: ['#3B9EFF', '#006EE6'],
    title: { ar: 'الوسائط والمكالمات', en: 'Media & Calls' },
    subtitle: { ar: 'التحميل، تحويل H.264، البصمات', en: 'Downloads, H.264, voice & calls' },
    rows: [
      { id: 'media_saver', kind: 'action', icon: 'download', gradient: ['#3B9EFF', '#006EE6'], title: { ar: 'حافظ الميديا', en: 'Media saver' }, desc: { ar: 'الريلز والقصص والصور والبصمات', en: 'Reels, stories, photos and voice' } },
      { id: 'postbtn', kind: 'toggle', icon: 'download', gradient: ['#1DA1F2', '#0D78C1'], title: { ar: 'أزرار التحميل', en: 'Download buttons' }, desc: { ar: 'على المنشورات والريلز', en: 'On posts and reels' }, defaultOn: true },
      { id: 'h264', kind: 'toggle', icon: 'film', gradient: ['#F06458', '#C93B30'], title: { ar: 'تحويل الفيديو إلى H.264', en: 'Convert videos to H.264' }, desc: { ar: 'لتشغيل الفيديو بكل معرض وواتساب', en: 'Ensures gallery & WhatsApp playback' }, defaultOn: true },
      { id: 'voice_pick', kind: 'action', icon: 'mic', gradient: ['#E05279', '#B92F57'], title: { ar: 'إرسال ملف صوتي كبصمة', en: 'Send audio file as voice message' } },
      { id: 'call_rec', kind: 'toggle', icon: 'call', gradient: ['#34C779', '#1D9A58'], title: { ar: 'تسجيل المكالمات', en: 'Call recording' }, desc: { ar: 'الطرفان. أخبر الطرف الآخر', en: 'Both sides. Tell the other person' }, defaultOn: false },
    ],
  },
  {
    id: 'reels',
    group: 'experience',
    icon: 'play',
    gradient: ['#F45D6C', '#CC3346'],
    title: { ar: 'الريلز والستوري', en: 'Reels & Stories' },
    subtitle: { ar: 'المنشنات المخفية، أعلى دقة، التشغيل', en: 'Mentions, max quality, autoplay' },
    rows: [
      { id: 'mentions', kind: 'toggle', icon: 'at', gradient: ['#F5A524', '#CC7A00'], title: { ar: 'علامة منشنات الستوري', en: 'Story mentions mark' }, desc: { ar: 'علامة @ بعدد الحسابات المذكورة حتى المخفية', en: 'Shows @ badge with mentioned accounts' }, defaultOn: true },
      { id: 'quality', kind: 'toggle', icon: 'quality', gradient: ['#F45D6C', '#CC3346'], title: { ar: 'أعلى دقة للفيديو والريلز', en: 'Highest video quality' }, desc: { ar: 'تشتغل الريلز دائماً بأعلى دقة', en: 'Always play in best quality' }, defaultOn: true },
      { id: 'autoplay', kind: 'toggle', icon: 'pause', gradient: ['#6E7A8A', '#4B5563'], title: { ar: 'إيقاف التشغيل التلقائي', en: 'Stop video autoplay' }, desc: { ar: 'أعد تشغيل إنستغرام للتطبيق', en: 'Restart Instagram to apply' }, defaultOn: false },
    ],
  },
  {
    id: 'hiding',
    group: 'experience',
    icon: 'eye_off',
    gradient: ['#8B66E8', '#623CC2'],
    title: { ar: 'إخفاء العناصر', en: 'Hide Elements' },
    subtitle: { ar: 'المقترحات، Meta AI، شريط التبويب', en: 'Suggested posts, Meta AI, tabs' },
    rows: [
      { id: 'sugg_posts', kind: 'toggle', icon: 'slash', gradient: ['#7B6BF2', '#5242CC'], title: { ar: 'إخفاء المنشورات المقترحة', en: 'Hide suggested posts' }, desc: { ar: 'فقط منشورات الحسابات التي تتابعها', en: 'Only followed accounts in feed' }, defaultOn: true },
      { id: 'counts', kind: 'toggle', icon: 'hash', gradient: ['#23A89A', '#137A70'], title: { ar: 'إخفاء الأرقام', en: 'Hide numbers' }, desc: { ar: 'المتابعون والمتابَعون وعدد الإعجابات', en: 'Followers, following & likes' }, defaultOn: false },
      { id: 'meta_ai', kind: 'toggle', icon: 'eye_off', gradient: ['#6E6CF6', '#4845D2'], title: { ar: 'إخفاء Meta AI', en: 'Hide Meta AI' }, desc: { ar: 'من البحث والرسائل والقوائم', en: 'From search, chats and menus' }, defaultOn: true },
      { id: 'threads', kind: 'toggle', icon: 'note', gradient: ['#6E7A8A', '#4B5563'], title: { ar: 'إخفاء ثريدز من الموجز', en: 'Hide Threads in the feed' }, desc: { ar: 'يخفي بطاقات ثريدز بين المنشورات', en: 'Folds away Threads cards' }, defaultOn: false },
      { id: 'notes_row', kind: 'toggle', icon: 'chat', gradient: ['#F5963E', '#D46B15'], title: { ar: 'إخفاء صف الملاحظات بالرسائل', en: 'Hide notes row in Messages' }, desc: { ar: 'يشيل صف الملاحظات من أعلى الرسائل', en: 'Removes notes tray in inbox' }, defaultOn: false },
      { id: 'tabs', kind: 'action', icon: 'grid', gradient: ['#8B66E8', '#623CC2'], title: { ar: 'أزرار الشريط السفلي', en: 'Bottom tabs' }, desc: { ar: 'اختر الأزرار التي تريد إخفاءها', en: 'Choose which tabs to hide' } },
    ],
  },
  {
    id: 'look',
    group: 'experience',
    icon: 'palette',
    gradient: ['#B066E8', '#833AC2'],
    title: { ar: 'المظهر والخطوط', en: 'Appearance & Fonts' },
    subtitle: { ar: 'خط التطبيق، الإيموجي، خطوط الستوري', en: 'App font, emoji, story fonts' },
    rows: [
      { id: 'app_font', kind: 'action', icon: 'font', gradient: ['#B066E8', '#833AC2'], title: { ar: 'خط التطبيق', en: 'App font' }, desc: { ar: 'اختر ملف ‎.ttf أو ‎.otf', en: 'Choose a .ttf or .otf file' } },
      { id: 'app_emoji', kind: 'action', icon: 'emoji', gradient: ['#F5B82E', '#CC8800'], title: { ar: 'إيموجي التطبيق', en: 'App emoji' }, desc: { ar: 'اختر ملف خط إيموجي مخصص', en: 'Choose an emoji font file' } },
      { id: 'story_fonts', kind: 'action', icon: 'font', gradient: ['#9F6CE8', '#7340C2'], title: { ar: 'خطوط الستوري', en: 'Story fonts' }, desc: { ar: 'خطوطك بجانب خطوط الستوري الأصلية', en: 'Your fonts next to Instagram fonts' } },
      { id: 'fonts_repo', kind: 'action', icon: 'download', gradient: ['#3B9EFF', '#006EE6'], title: { ar: 'متجر الخطوط والإيموجي', en: 'Fonts & emoji store' }, desc: { ar: 'تصفح وحمّل وطبّق مع معاينة', en: 'Preview, download and apply' }, targetScreen: 'fonts_repo' },
      { id: 'look_page', kind: 'action', icon: 'palette', gradient: ['#B066E8', '#833AC2'], title: { ar: 'سمات Instagram', en: 'Instagram Themes' }, desc: { ar: '24 سمة تُطبّق على واجهة Instagram مباشرة', en: '24 live themes applied to Instagram UI' }, targetScreen: 'themes' },
      { id: 'font_reset', kind: 'action', icon: 'reset', gradient: ['#6E7A8A', '#4B5563'], title: { ar: 'إعادة الخط والإيموجي إلى الافتراضي', en: 'Reset font and emoji to defaults' } },
      { id: 'translate_lang', kind: 'action', icon: 'translate', gradient: ['#23A89A', '#137A70'], title: { ar: 'لغة الترجمة', en: 'Translate to' }, desc: { ar: 'العربية', en: 'Arabic' } },
    ],
  },
  {
    id: 'tools',
    group: 'system',
    icon: 'bug',
    gradient: ['#E86B47', '#C04422'],
    title: { ar: 'الأدوات', en: 'Tools' },
    subtitle: { ar: 'التشخيص، الاستخدام، MetaConfig', en: 'Diagnostics, usage, MetaConfig' },
    rows: [
      { id: 'employee', kind: 'toggle', icon: 'badge', gradient: ['#2D9CFF', '#006EE6'], title: { ar: 'وضع الموظف', en: 'Employee mode' }, desc: { ar: 'أعد تشغيل إنستغرام للتطبيق', en: 'Restart Instagram to apply' }, defaultOn: false },
      { id: 'diag', kind: 'action', icon: 'bug', gradient: ['#E86B47', '#C04422'], title: { ar: 'التشخيص', en: 'Diagnostics' } },
      { id: 'trace', kind: 'toggle', icon: 'trace', gradient: ['#7B6BF2', '#5242CC'], title: { ar: 'سجل التتبع', en: 'Trace log' }, desc: { ar: 'الشاشات ومسارات الشبكة دون المحتوى', en: 'Screens and network paths' }, defaultOn: false },
      { id: 'usage', kind: 'action', icon: 'chart', gradient: ['#26B5E8', '#0D86B8'], title: { ar: 'إحصائيات الاستخدام', en: 'Usage statistics' }, desc: { ar: 'الوقت المقضي بإنستجرام يومياً', en: 'Time spent per day and section' } },
      { id: 'metaconfig', kind: 'action', icon: 'gear', gradient: ['#6E7A8A', '#4B5563'], title: { ar: 'إعدادات MetaConfig', en: 'MetaConfig settings' }, desc: { ar: 'استيراد وتصدير وعرض mc_overrides.json', en: 'Import, export & view overrides' } },
    ],
  },
  {
    id: 'general',
    group: 'system',
    icon: 'gear',
    gradient: ['#7C8798', '#525B6B'],
    title: { ar: 'عام', en: 'General' },
    subtitle: { ar: 'النسخ الاحتياطي، التحديثات، اللغة', en: 'Backups, updates, language, about' },
    rows: [
      { id: 'about', kind: 'action', icon: 'info', gradient: ['#6E6CF6', '#4845D2'], title: { ar: 'حول SAFSATA', en: 'About SAFSATA' }, targetScreen: 'about' },
      { id: 'backup', kind: 'action', icon: 'tune', gradient: ['#3B9EFF', '#006EE6'], title: { ar: 'خيارات النسخة الاحتياطية', en: 'Backup Options' } },
      { id: 'ota', kind: 'action', icon: 'download', gradient: ['#34C779', '#1D9A58'], title: { ar: 'تحديث الإعدادات', en: 'Update Settings' } },
      { id: 'library', kind: 'action', icon: 'grid', gradient: ['#8B66E8', '#623CC2'], title: { ar: 'المكتبة', en: 'Library' } },
      { id: 'crashes', kind: 'action', icon: 'bug', gradient: ['#F05D6C', '#C93849'], title: { ar: 'تقارير الأعطال', en: 'Crash reports' } },
      { id: 'language', kind: 'action', icon: 'translate', gradient: ['#2D9CFF', '#006EE6'], title: { ar: 'اللغة', en: 'Language' } },
    ],
  },
];

export interface DmDemoEntry {
  id: string;
  kind: 'deleted' | 'edited';
  at: string;
  sent: string;
  sender: string;
  thread: string;
  text: string;
  oldText?: string;
}

export const DEMO_DM_ENTRIES: DmDemoEntry[] = [
  {
    id: 'dm1',
    kind: 'deleted',
    at: '2026-12-18 19:42',
    sent: '2026-12-18 19:40',
    sender: 'mustafa.iq',
    thread: '8f3a1c2d',
    text: 'دزلي الملف الجديد قبل الساعة 9 بالليل إذا تكدر.',
  },
  {
    id: 'dm2',
    kind: 'edited',
    at: '2026-12-18 18:15',
    sent: '2026-12-18 18:12',
    sender: 'sara.design',
    thread: '4b92e710',
    oldText: 'الموعد باجر الساعة 6',
    text: 'الموعد باجر الساعة 7 مساءً بالمكتب',
  },
  {
    id: 'dm3',
    kind: 'deleted',
    at: '2026-12-18 14:03',
    sent: '2026-12-18 14:01',
    sender: 'ali_dev',
    thread: 'c109a4f8',
    text: 'تمام، شفت التعديلات والواجهة طالعة مرتبة جداً.',
  },
];

export interface DemoChat {
  id: string;
  name: string;
  handle: string;
  initialHidden: boolean;
}

export const DEMO_CHATS: DemoChat[] = [
  { id: 'c1', name: 'مصطفى الكرخي', handle: '@mustafa.iq', initialHidden: true },
  { id: 'c2', name: 'مجموعة العمل', handle: 'group · 6', initialHidden: false },
  { id: 'c3', name: 'سارة علي', handle: '@sara.design', initialHidden: false },
  { id: 'c4', name: 'أحمد حسن', handle: '@ahmed.dev', initialHidden: false },
];

export interface DemoStoreItem {
  id: string;
  name: string;
  kind: 'font' | 'emoji';
  format: string;
  sizeMb: string;
  source: string;
  previewFont: string;
  initialDownloaded?: boolean;
}

export const DEMO_STORE_ITEMS: DemoStoreItem[] = [
  {
    id: 'f_sf_arabic',
    name: 'SF Arabic Rounded',
    kind: 'font',
    format: 'TTF',
    sizeMb: '1.8 MB',
    source: 'SAFSATA Repo',
    previewFont: "'IBM Plex Sans Arabic', 'Plus Jakarta Sans', sans-serif",
    initialDownloaded: true,
  },
  {
    id: 'f_cairo_pro',
    name: 'IBM Plex Sans Arabic',
    kind: 'font',
    format: 'OTF',
    sizeMb: '2.3 MB',
    source: 'SAFSATA Repo',
    previewFont: "'IBM Plex Sans Arabic', sans-serif",
  },
  {
    id: 'e_ios18',
    name: 'iOS 18 Emoji Set',
    kind: 'emoji',
    format: 'TTF',
    sizeMb: '24.6 MB',
    source: 'SAFSATA Repo',
    previewFont: 'inherit',
  },
  {
    id: 'f_jakarta',
    name: 'Plus Jakarta Display',
    kind: 'font',
    format: 'TTF',
    sizeMb: '1.1 MB',
    source: 'SAFSATA Repo',
    previewFont: "'Plus Jakarta Sans', sans-serif",
  },
];

