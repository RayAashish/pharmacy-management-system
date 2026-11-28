import React, { useEffect, useState } from 'react';
import { resolveMediaUrl } from '../platform/apiClient';
import { BrandLogo } from './BrandLogo';

interface StoreLogoProps {
  logoUrl?: string | null;
  storeName?: string;
  size?: number;
  monochrome?: boolean;
  className?: string;
}

export const StoreLogo: React.FC<StoreLogoProps> = ({
  logoUrl,
  storeName = 'Pharmacy Logo',
  size = 24,
  monochrome = false,
  className = '',
}) => {
  const [imgFailed, setImgFailed] = useState(false);

  useEffect(() => {
    setImgFailed(false);
  }, [logoUrl]);
  const custom = Boolean(logoUrl && logoUrl !== '/logo.svg' && !imgFailed);

  if (custom && logoUrl) {
    return (
      <img
        src={resolveMediaUrl(logoUrl)}
        alt={storeName}
        style={{ width: size, height: size }}
        onError={() => setImgFailed(true)}
        className={`rounded object-contain border border-[#E2E8F0] bg-white ${className}`}
      />
    );
  }

  return <BrandLogo size={size} monochrome={monochrome} className={className} />;
};
