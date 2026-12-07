interface BrandLogoProps {
  size?: 'sm' | 'md' | 'lg';
  className?: string;
}

const SIZE_CLASSES: Record<NonNullable<BrandLogoProps['size']>, string> = {
  sm: 'h-8 w-8 rounded-lg',
  md: 'h-9 w-9 rounded-xl',
  lg: 'h-14 w-14 rounded-2xl',
};

export function BrandLogo({ size = 'md', className = '' }: BrandLogoProps) {
  return (
    <img
      src="/logo.png"
      alt="DSA Tracker logo"
      className={`${SIZE_CLASSES[size]} shrink-0 object-cover shadow-xs ring-1 ring-white/10 ${className}`.trim()}
    />
  );
}
