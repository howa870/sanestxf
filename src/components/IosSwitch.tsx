interface IosSwitchProps {
  checked: boolean;
  onColor: string;
  offColor: string;
  label: string;
  onToggle?: () => void;
}

export function IosSwitch({ checked, onColor, offColor, label, onToggle }: IosSwitchProps) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={label}
      dir="ltr"
      onClick={(e) => {
        if (onToggle) {
          e.stopPropagation();
          onToggle();
        }
      }}
      className="relative inline-flex h-[28px] w-[48px] shrink-0 items-center rounded-full transition-colors duration-200 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#0A84FF]"
      style={{ backgroundColor: checked ? onColor : offColor }}
    >
      <span
        className="pointer-events-none absolute top-[3px] left-[3px] h-[22px] w-[22px] rounded-full bg-white shadow-[0_1px_3px_rgba(0,0,0,0.3)] transition-transform duration-200"
        style={{
          transform: checked ? 'translateX(20px)' : 'translateX(0px)',
        }}
      />
    </button>
  );
}
