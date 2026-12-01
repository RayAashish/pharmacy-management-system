export type AppTargetMode = 'pharmacy' | 'admin';

export const APP_TARGET: AppTargetMode =
  import.meta.env.VITE_APP_TARGET === 'admin' ? 'admin' : 'pharmacy';

export const IS_ADMIN_APP = APP_TARGET === 'admin';
export const IS_PHARMACY_APP = APP_TARGET === 'pharmacy';

export const SHOW_DEMO_SHORTCUTS =
  IS_PHARMACY_APP && import.meta.env.VITE_SHOW_DEMO_SHORTCUTS === 'true';

export const REQUIRE_HOST_SWITCH_AUTH =
  import.meta.env.VITE_REQUIRE_HOST_SWITCH_AUTH === 'true';
