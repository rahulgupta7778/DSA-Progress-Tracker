import { useId } from 'react';
import type { BadgeProgress, BadgeTier } from '../domain/badges';

interface TierMetalStops {
  rimLight: string;
  rimMid: string;
  rimDark: string;
  glow: string;
  innerTop: string;
  innerBottom: string;
  text: string;
  accent: string;
}

const UNLOCKED_METALS: Record<BadgeTier, TierMetalStops> = {
  GOLD: {
    rimLight: '#FEF08A',
    rimMid: '#F59E0B',
    rimDark: '#92400E',
    glow: 'rgba(245, 158, 11, 0.42)',
    innerTop: '#241B0A',
    innerBottom: '#0E0B05',
    text: '#FEF08A',
    accent: '#FBBF24',
  },
  EMERALD: {
    rimLight: '#A7F3D0',
    rimMid: '#10B981',
    rimDark: '#065F46',
    glow: 'rgba(16, 185, 129, 0.38)',
    innerTop: '#0B241C',
    innerBottom: '#06110E',
    text: '#A7F3D0',
    accent: '#34D399',
  },
  COBALT: {
    rimLight: '#BFDBFE',
    rimMid: '#3B82F6',
    rimDark: '#1E3A8A',
    glow: 'rgba(59, 130, 246, 0.40)',
    innerTop: '#0F1E3A',
    innerBottom: '#080F1E',
    text: '#DBEAFE',
    accent: '#60A5FA',
  },
  BRONZE: {
    rimLight: '#FED7AA',
    rimMid: '#EA8C44',
    rimDark: '#7C2D12',
    glow: 'rgba(234, 140, 68, 0.36)',
    innerTop: '#26150B',
    innerBottom: '#110A06',
    text: '#FED7AA',
    accent: '#FB923C',
  },
};

export function getTierBorderHex(tier: BadgeTier): string {
  return UNLOCKED_METALS[tier].rimMid;
}

export function getTierGlowRgba(tier: BadgeTier): string {
  return UNLOCKED_METALS[tier].glow;
}

/**
 * Custom LeetCode-inspired 3D faceted hexagonal metallic badge emblem.
 * Renders vivid machined metallic gradients + specular sheen when achieved,
 * and a dimmed monochrome outline medallion when locked.
 */
export function BadgeMedalSvg({
  badge,
  size = 88,
}: {
  badge: BadgeProgress;
  size?: number;
}) {
  const uid = useId().replace(/:/g, '');
  const metal = UNLOCKED_METALS[badge.tier];
  const isUnlocked = badge.isUnlocked;
  const isFinisher = badge.id === 'milestone:roadmap';
  const subCaption = badge.category === 'PHASE' ? 'PHASE' : 'SOLVED';

  const codeFontSize =
    badge.emblemCode.length >= 3 ? 23 : badge.emblemCode.length === 2 ? 27 : 31;

  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 120 120"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      aria-hidden="true"
      className="select-none shrink-0"
    >
      <defs>
        <linearGradient id={`rim-${uid}`} x1="16" y1="8" x2="104" y2="112" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor={isUnlocked ? metal.rimLight : '#64748B'} />
          <stop offset="48%" stopColor={isUnlocked ? metal.rimMid : '#475569'} />
          <stop offset="100%" stopColor={isUnlocked ? metal.rimDark : '#334155'} />
        </linearGradient>

        <linearGradient id={`inner-${uid}`} x1="25" y1="18" x2="95" y2="102" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor={isUnlocked ? metal.innerTop : '#1E293B'} />
          <stop offset="100%" stopColor={isUnlocked ? metal.innerBottom : '#0F172A'} />
        </linearGradient>

        <linearGradient id={`sheen-${uid}`} x1="15" y1="10" x2="88" y2="82" gradientUnits="userSpaceOnUse">
          <stop offset="0%" stopColor="#FFFFFF" stopOpacity={isUnlocked ? 0.24 : 0.05} />
          <stop offset="45%" stopColor="#FFFFFF" stopOpacity={isUnlocked ? 0.06 : 0.01} />
          <stop offset="100%" stopColor="#FFFFFF" stopOpacity="0" />
        </linearGradient>

        {isUnlocked && (
          <radialGradient id={`aura-${uid}`} cx="50%" cy="50%" r="50%">
            <stop offset="0%" stopColor={metal.rimMid} stopOpacity="0.45" />
            <stop offset="100%" stopColor={metal.rimMid} stopOpacity="0" />
          </radialGradient>
        )}
      </defs>

      {/* Ambient luminous halo behind achieved badges */}
      {isUnlocked && <circle cx="60" cy="60" r="56" fill={`url(#aura-${uid})`} />}

      {/* Outer beveled hexagon (LeetCode signature silhouette) */}
      <polygon
        points="60,7 106,33.5 106,86.5 60,113 14,86.5 14,33.5"
        fill={`url(#rim-${uid})`}
        opacity={isUnlocked ? 1 : 0.52}
      />

      {/* Top-left bright chamfer facet for 3D machined edge */}
      <polygon
        points="60,7 106,33.5 97,38.5 60,17 23,38.5 14,33.5"
        fill="#FFFFFF"
        fillOpacity={isUnlocked ? 0.28 : 0.06}
      />

      {/* Bottom-right shadow chamfer facet */}
      <polygon
        points="60,113 106,86.5 97,81.5 60,103 23,81.5 14,86.5"
        fill="#000000"
        fillOpacity={isUnlocked ? 0.32 : 0.2}
      />

      {/* Inner enameled dark hexagon plate */}
      <polygon
        points="60,16 98,38 98,82 60,104 22,82 22,38"
        fill={`url(#inner-${uid})`}
        stroke={isUnlocked ? metal.rimLight : '#475569'}
        strokeOpacity={isUnlocked ? 0.55 : 0.35}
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
          fill={isUnlocked ? metal.rimLight : '#64748B'}
          opacity={isUnlocked ? 0.95 : 0.45}
        />
      ) : (
        <polygon
          points="60,23 62.1,27.5 67,28 63.3,31.3 64.3,36 60,33.5 55.7,36 56.7,31.3 53,28 57.9,27.5"
          fill={isUnlocked ? metal.accent : '#64748B'}
          opacity={isUnlocked ? 0.95 : 0.4}
        />
      )}

      {/* Centered metallic emblem code (1, 10, 25, 100, 502, P1..P9) */}
      <text
        x="60"
        y="65"
        textAnchor="middle"
        dominantBaseline="central"
        fill={isUnlocked ? metal.text : '#94A3B8'}
        fontSize={codeFontSize}
        fontWeight="800"
        fontFamily="ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace"
        letterSpacing="-0.5"
        opacity={isUnlocked ? 1 : 0.55}
      >
        {badge.emblemCode}
      </text>

      {/* Micro category caption inside lower medallion */}
      <text
        x="60"
        y="85"
        textAnchor="middle"
        fill={isUnlocked ? metal.accent : '#64748B'}
        fontSize="8.5"
        fontWeight="700"
        letterSpacing="1.6"
        fontFamily="system-ui, -apple-system, sans-serif"
        opacity={isUnlocked ? 0.9 : 0.45}
      >
        {subCaption}
      </text>

      {/* Bottom vertex lock badge when not unlocked */}
      {!isUnlocked && (
        <g transform="translate(51, 92)">
          <circle cx="9" cy="9" r="9" fill="#0F172A" stroke="#475569" strokeWidth="1.2" />
          <rect x="5.5" y="8.5" width="7" height="5.5" rx="1.2" fill="#94A3B8" />
          <path
            d="M7 8.5 V6.8 A2 2 0 0 1 11 6.8 V8.5"
            stroke="#94A3B8"
            strokeWidth="1.3"
            fill="none"
            strokeLinecap="round"
          />
        </g>
      )}
    </svg>
  );
}
