export default function EditorialArt({ className = '' }) {
  return (
    <div className={`relative h-full w-full overflow-hidden bg-surface ${className}`}>
      <svg
        viewBox="0 0 420 420"
        fill="none"
        xmlns="http://www.w3.org/2000/svg"
        className="h-full w-full object-cover"
        aria-hidden="true"
      >
        {/* Subtle architectural grid lines */}
        <line x1="0" y1="140" x2="420" y2="140" stroke="#e4e8e7" strokeWidth="1" />
        <line x1="0" y1="280" x2="420" y2="280" stroke="#e4e8e7" strokeWidth="1" />
        <line x1="210" y1="0" x2="210" y2="420" stroke="#e4e8e7" strokeWidth="1" />

        {/* Ice-blue geometric starburst / modular accent (top-right) */}
        <polygon points="340,20 420,20 420,180 355,145 375,90" fill="#d6e6ee" />

        {/* Connected modular node graph (top-left) */}
        <path d="M20 75 Q110 25 225 65" stroke="#111111" strokeWidth="1.5" fill="none" />
        <path d="M12 130 Q120 120 220 35" stroke="#111111" strokeWidth="1.5" fill="none" />
        <path d="M80 155 Q175 110 255 85" stroke="#111111" strokeWidth="1.5" fill="none" />

        <rect x="44" y="42" width="38" height="38" transform="rotate(-14 44 42)" fill="#111111" />
        <rect x="155" y="14" width="36" height="36" transform="rotate(-18 155 14)" fill="#111111" />
        <rect x="92" y="138" width="42" height="42" transform="rotate(-16 92 138)" fill="#111111" />
        <rect x="218" y="68" width="36" height="36" transform="rotate(-18 218 68)" fill="#111111" />

        {/* Vermilion coral triangle */}
        <polygon points="118,62 192,66 156,136" fill="#e8452c" />

        {/* Coral editorial block (bottom-left) */}
        <polygon points="0,255 58,285 92,355 145,420 0,420" fill="#e8452c" />

        {/* Steel-blue modular rectangular bar with sharp cutout */}
        <g transform="rotate(14 210 250)">
          <rect x="65" y="198" width="265" height="92" fill="#588ba8" />
          <rect x="242" y="218" width="52" height="52" fill="#ffffff" />
        </g>

        {/* Bold ink-black architectural arrow */}
        <g transform="rotate(24 210 340)">
          <polygon points="196,265 268,362 124,362" fill="#111111" />
          <rect x="180" y="352" width="32" height="82" fill="#111111" />
        </g>

        {/* Ice-blue geometric cross grid (bottom-right) */}
        <g fill="#d6e6ee">
          <rect x="305" y="315" width="26" height="26" />
          <rect x="345" y="315" width="26" height="26" />
          <rect x="385" y="315" width="26" height="26" />
          <rect x="305" y="355" width="26" height="26" />
          <rect x="345" y="355" width="26" height="26" />
          <rect x="385" y="355" width="26" height="26" />
        </g>
      </svg>
    </div>
  )
}
