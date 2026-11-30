import { Link } from "react-router-dom";

/** Parche "BD": círculo rojo con costura, como el de una chaqueta de crew. */
export function BrandMark({ size = 36, className = "" }: { size?: number; className?: string }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 48 48"
      className={className}
      role="img"
      aria-label="Black Deck TCG"
    >
      <circle cx="24" cy="24" r="22" fill="#000" stroke="#e11d2e" strokeWidth="3" />
      <circle
        cx="24"
        cy="24"
        r="17.5"
        fill="none"
        stroke="#efebe4"
        strokeOpacity="0.55"
        strokeWidth="1"
        strokeDasharray="2.5 2.2"
      />
      <text
        x="24"
        y="29.4"
        textAnchor="middle"
        fontFamily='"Dela Gothic One", "Arial Black", sans-serif'
        fontSize="15"
        fill="#efebe4"
      >
        BD
      </text>
    </svg>
  );
}

/** Marca completa: parche + nombre. Con `to` es un enlace al inicio. */
export function Brand({ to, size = 36 }: { to?: string; size?: number }) {
  const content = (
    <span className="flex items-center gap-2.5">
      <BrandMark size={size} />
      <span className="flex items-baseline gap-1.5">
        <span className="display text-[1.2rem] leading-none text-bone">Black Deck</span>
        <span className="bg-signal px-1.5 py-0.5 font-display text-[0.65rem] leading-none text-white">TCG</span>
      </span>
    </span>
  );
  return to ? (
    <Link to={to} aria-label="Black Deck TCG, ir al inicio" className="shrink-0">
      {content}
    </Link>
  ) : (
    content
  );
}
