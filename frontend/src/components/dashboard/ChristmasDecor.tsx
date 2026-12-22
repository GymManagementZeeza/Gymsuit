/**
 * Seasonal Christmas decorations for the staff dashboard: falling snow and a
 * string of lights under the header. Purely decorative (pointer-events: none,
 * aria-hidden). Colours are swapped by the `.xmas` rules in globals.css.
 * To turn the theme off, remove <ChristmasDecor /> and the `xmas` class in DashboardShell.
 */

const FLAKES = 42;
const BULBS = 28;
const BULB_COLORS = ["#d62839", "#f4c542", "#1f8a4c", "#3a86ff"];

// Deterministic pseudo-random so server and client render the same markup.
function rand(seed: number) {
  const x = Math.sin(seed * 9301 + 49297) * 233280;
  return x - Math.floor(x);
}

export function Snowfall() {
  return (
    <div className="xmas-snow" aria-hidden="true">
      {Array.from({ length: FLAKES }, (_, i) => {
        // Fixed-precision strings so SSR and hydration produce identical style attributes.
        const f = (n: number, d = 2) => n.toFixed(d);
        const size = `${f(3 + rand(i) * 5, 1)}px`;
        return (
          <span
            key={i}
            style={{
              left: `${f(rand(i + 100) * 100)}%`,
              width: size,
              height: size,
              opacity: f(0.45 + rand(i + 200) * 0.5),
              animationDuration: `${f(9 + rand(i + 300) * 12)}s, ${f(3 + rand(i + 400) * 3)}s`,
              animationDelay: `-${f(rand(i + 500) * 20)}s, -${f(rand(i + 600) * 4)}s`,
            }}
          />
        );
      })}
    </div>
  );
}

export function LightString() {
  return (
    <div className="xmas-lights" aria-hidden="true">
      {Array.from({ length: BULBS }, (_, i) => (
        <span
          key={i}
          style={{
            background: BULB_COLORS[i % BULB_COLORS.length],
            color: BULB_COLORS[i % BULB_COLORS.length],
            animationDelay: `${(i % 4) * 0.45}s`,
          }}
        />
      ))}
    </div>
  );
}

/** A small Santa hat, positioned over the top-right corner of its (relative) parent. */
export function SantaHat({ className = "" }: { className?: string }) {
  return (
    <svg
      viewBox="0 0 64 56"
      aria-hidden="true"
      className={`pointer-events-none absolute ${className}`}
    >
      {/* hat body, flopping to the right */}
      <path d="M8 42 C 12 22, 26 6, 44 8 C 54 9, 58 18, 56 30 L 50 26 C 48 18, 42 16, 36 20 C 30 25, 28 34, 30 42 Z" fill="#c8102e" />
      <path d="M36 20 C 30 25, 28 34, 30 42 L 24 42 C 24 32, 28 24, 36 20 Z" fill="#9e0b23" opacity="0.55" />
      {/* fur brim */}
      <rect x="2" y="38" width="38" height="12" rx="6" fill="#fff" stroke="#e7e2da" strokeWidth="1" />
      {/* pom-pom */}
      <circle cx="55" cy="32" r="7" fill="#fff" stroke="#e7e2da" strokeWidth="1" />
    </svg>
  );
}
