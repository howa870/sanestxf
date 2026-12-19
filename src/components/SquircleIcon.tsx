import {
  Activity,
  Archive,
  AtSign,
  BadgeCheck,
  BarChart3,
  Bell,
  Bookmark,
  CalendarClock,
  Clapperboard,
  Compass,
  Download,
  EyeOff,
  FileText,
  Ghost,
  Hand,
  Hash,
  History,
  Info,
  Languages,
  LayoutGrid,
  Lock,
  Maximize2,
  MessageCircle,
  Mic,
  Palette,
  PauseCircle,
  PhoneCall,
  Play,
  RotateCcw,
  Search,
  Settings,
  ShieldCheck,
  Slash,
  SlidersHorizontal,
  Smile,
  Type,
  Wrench,
  type LucideIcon,
} from 'lucide-react';
import type { IconKey } from '../data/safsataData';

interface SquircleIconProps {
  icon: IconKey;
  gradient: [string, string];
  size?: number;
  variant?: 'solid' | 'tinted';
  subtle?: boolean;
}

const ICON_MAP: Record<IconKey, LucideIcon> = {
  ghost: Ghost,
  shield: ShieldCheck,
  badge: BadgeCheck,
  play: Play,
  note: FileText,
  chat: MessageCircle,
  history: History,
  trace: Activity,
  touch: Hand,
  save: Archive,
  search: Search,
  bug: Wrench,
  font: Type,
  emoji: Smile,
  reset: RotateCcw,
  mic: Mic,
  call: PhoneCall,
  download: Download,
  eye_off: EyeOff,
  grid: LayoutGrid,
  chart: BarChart3,
  palette: Palette,
  film: Clapperboard,
  map: Compass,
  tune: SlidersHorizontal,
  gear: Settings,
  translate: Languages,
  info: Info,
  lock: Lock,
  bell: Bell,
  bookmark: Bookmark,
  at: AtSign,
  quality: Maximize2,
  pause: PauseCircle,
  calendar: CalendarClock,
  hash: Hash,
  slash: Slash,
};

export function SquircleIcon({
  icon,
  gradient,
  size = 34,
  variant = 'solid',
  subtle = false,
}: SquircleIconProps) {
  const Icon = ICON_MAP[icon] ?? SlidersHorizontal;
  const radius = Math.round(size * 0.285);
  const iconSize = Math.round(size * 0.52);

  if (variant === 'tinted') {
    return (
      <span
        aria-hidden="true"
        className="relative inline-flex shrink-0 items-center justify-center overflow-hidden"
        style={{
          width: size,
          height: size,
          borderRadius: radius,
          backgroundColor: `${gradient[0]}22`,
          border: `1px solid ${gradient[0]}40`,
          color: gradient[1],
        }}
      >
        <Icon size={iconSize} strokeWidth={2} />
      </span>
    );
  }

  return (
    <span
      aria-hidden="true"
      className="relative inline-flex shrink-0 items-center justify-center overflow-hidden text-white"
      style={{
        width: size,
        height: size,
        borderRadius: radius,
        background: `linear-gradient(155deg, ${gradient[0]} 0%, ${gradient[1]} 100%)`,
        boxShadow: subtle
          ? `inset 0 1px 0 rgba(255,255,255,0.28)`
          : `inset 0 1px 0 rgba(255,255,255,0.34), inset 0 -1px 0 rgba(0,0,0,0.16), 0 4px 10px -3px ${gradient[1]}70`,
      }}
    >
      {/* Subtle glass sheen across upper half */}
      <span
        className="pointer-events-none absolute inset-x-0 top-0 h-1/2"
        style={{
          background:
            'linear-gradient(180deg, rgba(255,255,255,0.24) 0%, rgba(255,255,255,0) 100%)',
        }}
      />
      <Icon
        size={iconSize}
        strokeWidth={2}
        className="relative drop-shadow-[0_1px_1px_rgba(0,0,0,0.22)]"
      />
    </span>
  );
}
