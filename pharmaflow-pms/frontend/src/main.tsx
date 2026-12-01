import React from 'react';
import ReactDOM from 'react-dom/client';
import App from './App';
import { IS_ADMIN_APP } from './config/appTarget';
import { isTauriRuntime } from './platform/tauriBridge';
import './index.css';

if (IS_ADMIN_APP && !isTauriRuntime() && 'serviceWorker' in navigator) {
  window.addEventListener('load', () => {
    void navigator.serviceWorker.register('/admin-sw.js').catch(() => null);
  });
}

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>
);
