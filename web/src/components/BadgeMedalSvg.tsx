import { useId } from 'react';
import type { BadgeProgress, BadgeTier } from '../domain/badges';

export interface TierVisualTheme {
  rimLight: string;
  rimMid: string;
  rimDark: string;
  glow: string;
  innerTop: string;
  innerBottom: string;
  text: string;
  accent: string;
  /** Soft top wash & readable accent specifically calibrated for Light Theme */
  lightCardTop: string;
  lightBorder: string;
  lightShadow: string;
  lightAccentFg: string;
  lightTagBg: string;
}

const UNLOCKED_METALS: Record<BadgeTier, TierVisualTheme> = {
  GOLD: {
    rimLight: '#FEF08A',
    rimMid: '#F59E0B',
    rimDark: '#92400E',
    glow: 'rgba(245, 158, 11, 0.40)',
    innerTop: '#2B1F09',
    innerBottom: '#130D04',
    text: '#FEF08A',
    accent: '#FBBF24',
    lightCardTop: '#FFFBEB',
    lightBorder: '#F59E0B',
    lightShadow: 'rgba(245, 158, 11, 0.18)',
    lightAccentFg: '#B45309',
    lightTagBg: '#FEF3C7',
  },
  EMERALD: {
    rimLight: '#A7F3D0',
    rimMid: '#10B981',
    rimDark: '#065F46',
    glow: 'rgba(16, 185, 129, 0.36)',
    innerTop: '#0B291F',
    innerBottom: '#061510',
    text: '#A7F3D0',
    accent: '#34D399',
    lightCardTop: '#ECFDF5',
    lightBorder: '#10B981',
    lightShadow: 'rgba(16, 185, 129, 0.16)',
    lightAccentFg: '#047857',
    lightTagBg: '#D1FAE5',
  },
  COBALT: {
    rimLight: '#BFDBFE',
    rimMid: '#3B82F6',
    rimDark: '#1E3A8A',
    glow: 'rgba(59, 130, 246, 0.36)',
    innerTop: '#0F2244',
    innerBottom: '#081226',
    text: '#DBEAFE',
    accent: '#60A5FA',
    lightCardTop: '#EFF6FF',
    lightBorder: '#3B82F6',
    lightShadow: 'rgba(37, 99, 235, 0.15)',
    lightAccentFg: '#1D4ED8',
    lightTagBg: '#DBEAFE',
  },
  BRONZE: {
    rimLight: '#FED7AA',
    rimMid: '#EA8C44',
    rimDark: '#7C2D12',
    glow: 'rgba(234, 140, 68, 0.34)',
    innerTop: '#2B170B',
    innerBottom: '#140B06',
    text: '#FED7AA',
    accent: '#FB923C',
    lightCardTop: '#FFF7ED',
    lightBorder: '#EA8C44',
    lightShadow: 'rgba(234, 88, 12, 0.16)',
    lightAccentFg: '#C2410C',
    lightTagBg: '#FFEDD5',
  },
};

export function getTierVisual(tier: BadgeTier): TierVisualTheme {
  return UNLOCKED_METALS[tier];
}

export function getTierBorderHex(tier: BadgeTier): string {
  return UNLOCKED_METALS[tier].rimMid;
}

export function getTierGlowRgba(tier: BadgeTier): string {
  return UNLOCKED_METALS[tier].glow;
}

/**
 * Custom LeetCode-inspired 3D faceted hexagonal metallic badge emblem.
 * - Achieved: Rich machined metallic gradients, ambient breathing aura, periodic diagonal foil sheen,
 *   and optional celebratory showcase burst (expanding ring + corner metallic sparkles).
 * - Locked: Theme-native frosted silver (Light) or muted slate (Dark) medallion, completely calm & still.
 */
export function BadgeMedalSvg({
  badge,
  size = 88,
  isDark = false,
  animateSheen = true,
  shimmerDelayMs = 0,
  showcaseBurst = false,
}: {
  badge: BadgeProgress;
  size?: number;
  isDark?: boolean;
  animateSheen?: boolean;
  shimmerDelayMs?: number;
  showcaseBurst?: boolean;
}) {
  const uid = useId().replace(/:/g, '');
  const metal = UNLOCKED_METALS[badge.tier];
  const isUnlocked = badge.isUnlocked;
  const isFinisher = badge.id === 'milestone:roadmap';
  const subCaption = badge.category === 'PHASE' ? 'PHASE' : 'SOLVED';

  const codeFontSize =
    badge.emblemCode.length >= 3 ? 23 : badge.emblemCode.length === 2 ? 27 : 31;

  // Theme-calibrated locked palette (frosted silver in Light, subtle slate in Dark)
  const lockedRimLight = isDark ? '#64748B' : '#CBD5E1';
  const lockedRimMid = isDark ? '#475569' : '#94A3B8';
  const lockedRimDark = isDark ? '#334155' : '#64748B';
  const lockedInnerTop = isDark ? '#1E293B' : '#F8FAFC';
  const lockedInnerBottom = isDark ? '#0F172A' : '#E2E8F0';
  const lockedStroke = isDark ? '#475569' : '#CBD5E1';
  const lockedText = isDark ? '#94A3B8' : '#64748B';
  const lockedSub = isDark ? '#64748B' : '#94A3B8';
  const lockedPillBg = isDark ? '#0F172A' : '#FFFFFF';
  const lockedPillBorder = isDark ? '#475569' : '#CBD5E1';
  const lockedPillIcon = isDark ? '#94A3B8' : '#64748B';

  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 120 120"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      aria-hidden="true"
      className="select-none shrink-0 overflow-visible"
    >
      <defs>
        <linearGradient id={`rim-${uid}`} x1="16" y1="8" x2="104" y2="112" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor={isUnlocked ? metal.rimLight : lockedRimLight} />
          <stop offset="48%" stopColor={isUnlocked ? metal.rimMid : lockedRimMid} />
          <stop offset="100%" stopColor={isUnlocked ? metal.rimDark : lockedRimDark} />
        </linearGradient>

        <linearGradient id={`inner-${uid}`} x1="25" y1="18" x2="95" y2="102" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor={isUnlocked ? metal.innerTop : lockedInnerTop} />
          <stop offset="100%" stopColor={isUnlocked ? metal.innerBottom : lockedInnerBottom} />
        </linearGradient>

        <linearGradient id={`sheen-${uid}`} x1="15" y1="10" x2="88" y2="82" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor="#FFFFFF" stopOpacity={isUnlocked ? 0.24 : isDark ? 0.05 : 0.45} />
          <stop offset="45%" stopColor="#FFFFFF" stopOpacity={isUnlocked ? 0.06 : 0.02} />
          <stop offset="100%" stopColor="#FFFFFF" stopOpacity="0" />
        </linearGradient>

        <linearGradient id={`sweep-${uid}`} x1="0%" y1="0%" x2="100%" y2="0%">
          <stop offset="0%" stopColor="#FFFFFF" stopOpacity="0" />
          <stop offset="45%" stopColor="#FFFFFF" stopOpacity="0.46" />
          <stop offset="55%" stopColor={metal.rimLight} stopOpacity="0.52" />
          <stop offset="100%" stopColor="#FFFFFF" stopOpacity="0" />
        </linearGradient>

        <clipPath id={`hex-clip-${uid}`}>
          <polygon points="60,7 106,33.5 106,86.5 60,113 14,86.5 14,33.5" />
        </clipPath>

        {isUnlocked && (
          <radialGradient id={`aura-${uid}`} cx="50%" cy="50%" r="50%">
            <stop offset="0%" stopColor={metal.rimMid} stopOpacity={isDark ? 0.42 : 0.24} />
            <stop offset="100%" stopColor={metal.rimMid} stopOpacity="0" />
          </radialGradient>
        )}
      </defs>

      {/* Celebratory radiant ring ripple + corner sparkles for Detail Modal & Unlock Toast */}
      {isUnlocked && showcaseBurst && (
        <g>
          <circle
            cx="60"
            cy="60"
            r="46"
            stroke={metal.rimMid}
            strokeWidth="2.4"
            className="animate-badge-ring"
          />
          <circle
            cx="60"
            cy="60"
            r="40"
            stroke={metal.rimLight}
            strokeWidth="1.5"
            className="animate-badge-ring"
            style={{ animationDelay: '130ms' }}
          />
          {[
            { cx: 14, cy: 20, d: '80ms', s: 1 },
            { cx: 106, cy: 22, d: '160ms', s: 0.9 },
            { cx: 108, cy: 96, d: '220ms', s: 0.85 },
            { cx: 14, cy: 94, d: '260ms', s: 0.8 },
          ].map((sp, i) => (
            <g
              key={i}
              transform={`translate(${sp.cx}, ${sp.cy}) scale(${sp.s})`}
            >
              <path
                d="M0,-7 L1.8,-1.8 L7,0 L1.8,1.8 L0,7 L-1.8,1.8 L-7,0 L-1.8,-1.8 Z"
                fill={metal.rimLight}
                className="animate-badge-sparkle"
                style={{ animationDelay: sp.d }}
              />
            </g>
          ))}
        </g>
      )}

      {/* Ambient luminous halo behind achieved badges */}
      {isUnlocked && (
        <circle
          cx="60"
          cy="60"
          r="56"
          fill={`url(#aura-${uid})`}
          className={animateSheen ? 'animate-badge-aura' : undefined}
        />
      )}

      {/* Outer beveled hexagon (LeetCode signature silhouette) */}
      <polygon
        points="60,7 106,33.5 106,86.5 60,113 14,86.5 14,33.5"
        fill={`url(#rim-${uid})`}
        opacity={isUnlocked ? 1 : isDark ? 0.55 : 0.72}
      />

      {/* Top-left bright chamfer facet for 3D machined edge */}
      <polygon
        points="60,7 106,33.5 97,38.5 60,17 23,38.5 14,33.5"
        fill="#FFFFFF"
        fillOpacity={isUnlocked ? 0.28 : isDark ? 0.06 : 0.35}
      />

      {/* Bottom-right shadow chamfer facet */}
      <polygon
        points="60,113 106,86.5 97,81.5 60,103 23,81.5 14,86.5"
        fill="#000000"
        fillOpacity={isUnlocked ? 0.30 : isDark ? 0.20 : 0.08}
      />

      {/* Inner enameled hexagon plate */}
      <polygon
        points="60,16 98,38 98,82 60,104 22,82 22,38"
        fill={`url(#inner-${uid})`}
        stroke={isUnlocked ? metal.rimLight : lockedStroke}
        strokeOpacity={isUnlocked ? 0.55 : 0.7}
        strokeWidth="1.2"
      />

      {/* Glossy diagonal glass/enamel reflection */}
      <polygon
        points="60,16 98,38 98,56 22,74 22,38"
        fill={`url(#sheen-${uid})`}
      />

      {/* Decorative top vertex star / crown */}
      {isFinisher ? (
        <path
          d="M52 30 L55 24 L60 28 L65 24 L68 30 Z"
          fill={isUnlocked ? metal.rimLight : lockedSub}
          opacity={isUnlocked ? 0.95 : 0.6}
        />
      ) : (
        <polygon
          points="60,23 62.1,27.5 67,28 63.3,31.3 64.3,36 60,33.5 55.7,36 56.7,31.3 53,28 57.9,27.5"
          fill={isUnlocked ? metal.accent : lockedSub}
          opacity={isUnlocked ? 0.95 : 0.55}
        />
      )}

      {/* Centered metallic emblem code (1, 10, 25, 100, 502, P1..P9) */}
      <text
        x="60"
        y="65"
        textAnchor="middle"
        dominantBaseline="central"
        fill={isUnlocked ? metal.text : lockedText}
        fontSize={codeFontSize}
        fontWeight="800"
        fontFamily="ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace"
        letterSpacing="-0.5"
        opacity={isUnlocked ? 1 : 0.78}
      >
        {badge.emblemCode}
      </text>

      {/* Micro category caption inside lower medallion */}
      <text
        x="60"
        y="85"
        textAnchor="middle"
        fill={isUnlocked ? metal.accent : lockedSub}
        fontSize="8.5"
        fontWeight="700"
        letterSpacing="1.6"
        fontFamily="system-ui, -apple-system, sans-serif"
        opacity={isUnlocked ? 0.9 : 0.72}
      >
        {subCaption}
      </text>

      {/* Periodic diagonal metallic foil shimmer sweep (achieved medals only) */}
      {isUnlocked && animateSheen && (
        <g clipPath={`url(#hex-clip-${uid})`}>
          <g
            className="animate-badge-sheen"
            style={{ animationDelay: `${shimmerDelayMs}ms` }}
          >
            <rect
              x="42"
              y="-24"
              width="34"
              height="168"
              fill={`url(#sweep-${uid})`}
              transform="rotate(24 60 60)"
            />
          </g>
        </g>
      )}

      {/* Bottom vertex lock badge when not unlocked */}
      {!isUnlocked && (
        <g transform="translate(51, 92)">
          <circle cx="9" cy="9" r="9" fill={lockedPillBg} stroke={lockedPillBorder} strokeWidth="1.2" />
          <rect x="5.5" y="8.5" width="7" height="5.5" rx="1.2" fill={lockedPillIcon} />
          <path
            d="M7 8.5 V6.8 A2 2 0 0 1 11 6.8 V8.5"
            stroke={lockedPillIcon}
            strokeWidth="1.3"
            fill="none"
            strokeLinecap="round"
          />
        </g>
      )}
    </svg>
  );
}
