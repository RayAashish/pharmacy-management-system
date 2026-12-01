import { useEffect } from 'react';

export interface PosKeyboardEngineConfig {
  enabled: boolean;
  hasOpenOverlay: boolean;
  onFocusSearch: () => void;
  onFocusCart: () => void;
  onFocusCustomer: () => void;
  onOpenQuickRegisterCustomer: () => void;
  onHoldBill: () => void;
  onToggleHeldDrawer: () => void;
  onFocusBillDiscount: () => void;
  onToggleCurrency: () => void;
  onFocusPayment: () => void;
  onAddPaymentSplit: () => void;
  onExactPayment: () => void;
  onFinalizeBill: () => void;
  onOpenSubstitutesForActive: () => void;
  onToggleHelpModal: () => void;
  onEscapeHierarchy: () => void;
}

export function usePosKeyboardEngine(config: PosKeyboardEngineConfig): void {
  useEffect(() => {
    if (!config.enabled) return;

    const onKeyDown = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement | null;
      const inInput =
        target &&
        (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA' || target.tagName === 'SELECT');
      const cmdOrCtrl = e.metaKey || e.ctrlKey;
      const keyLower = e.key.toLowerCase();

      if (e.key === 'Escape') {
        e.preventDefault();
        config.onEscapeHierarchy();
        return;
      }

      if (e.key === 'F1') {
        e.preventDefault();
        config.onToggleHelpModal();
        return;
      }

      // When Controlled Drug / Receipt / Quick Customer / Held / Substitute modal is open,
      // let that modal handle its own Enter / Arrow keys without global background firing.
      if (config.hasOpenOverlay) {
        return;
      }

      if (e.key === 'F2' || (e.key === '/' && !inInput) || (cmdOrCtrl && keyLower === 'f')) {
        e.preventDefault();
        config.onFocusSearch();
        return;
      }

      if (e.key === 'F5' || (e.altKey && keyLower === 'c')) {
        e.preventDefault();
        config.onFocusCart();
        return;
      }

      if (e.key === 'F3') {
        e.preventDefault();
        config.onFocusCustomer();
        return;
      }

      if (e.altKey && keyLower === 'n') {
        e.preventDefault();
        config.onOpenQuickRegisterCustomer();
        return;
      }

      if (e.altKey && keyLower === 's') {
        e.preventDefault();
        config.onOpenSubstitutesForActive();
        return;
      }

      if (e.key === 'F4' || (cmdOrCtrl && keyLower === 'h')) {
        e.preventDefault();
        config.onHoldBill();
        return;
      }

      if (e.key === 'F9') {
        e.preventDefault();
        config.onToggleHeldDrawer();
        return;
      }

      if (e.key === 'F6') {
        e.preventDefault();
        config.onFocusBillDiscount();
        return;
      }

      if (e.key === 'F7') {
        e.preventDefault();
        config.onToggleCurrency();
        return;
      }

      if (e.key === 'F8') {
        e.preventDefault();
        config.onFocusPayment();
        return;
      }

      if (e.altKey && (e.key === '+' || e.key === '=')) {
        e.preventDefault();
        config.onAddPaymentSplit();
        return;
      }

      if (e.altKey && keyLower === 'e') {
        e.preventDefault();
        config.onExactPayment();
        return;
      }

      if (
        e.key === 'F12' ||
        (cmdOrCtrl && e.key === 'Enter') ||
        (cmdOrCtrl && keyLower === 'p')
      ) {
        e.preventDefault();
        config.onFinalizeBill();
      }
    };

    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [config]);
}
