import React from 'react';

interface BrandLogoProps {
  size?: number;
  monochrome?: boolean;
  className?: string;
}

export const BrandLogo: React.FC<BrandLogoProps> = ({
  size = 24,
  monochrome = false,
  className = '',
}) => {
  const bg = monochrome ? '#0F172A' : '#0F766E';
  const ring = monochrome ? '#334155' : '#14B8A6';
  const ribbon = monochrome ? '#E2E8F0' : '#99F6E4';

  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 64 64"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      className={className}
      aria-label="NepalPharma Logo"
    >
      <rect x="2" y="2" width="60" height="60" rx="15" fill={bg} />
      <rect
        x="2.75"
        y="2.75"
        width="58.5"
        height="58.5"
        rx="14.25"
        stroke={ring}
        strokeOpacity="0.4"
        strokeWidth="1.5"
      />
      <path d="M26 14H38V24.5H26V14Z" fill="#FFFFFF" />
      <path d="M26 39.5H38V50H26V39.5Z" fill="#FFFFFF" />
      <path d="M14 26H24.5V38H14V26Z" fill="#FFFFFF" />
      <path d="M39.5 26H50V38H39.5V26Z" fill="#FFFFFF" />
      <path
        d="M16 37.5C22.5 37.5 25.5 26.5 32 26.5C38.5 26.5 41.5 37.5 48 37.5"
        stroke={ribbon}
        strokeWidth="4.5"
        strokeLinecap="round"
      />
      <circle cx="32" cy="32" r="3" fill={bg} stroke="#FFFFFF" strokeWidth="2" />
    </svg>
  );
};
