import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
// Global styles. The order matters: Bootstrap, then the theme that overrides it.
import 'bootstrap/dist/css/bootstrap.min.css';
// The build trims this sheet to the bi-* names written whole in src (build/bootstrapIconsSubset.ts).
import 'bootstrap-icons/font/bootstrap-icons.css';
// Self-hosted variable fonts: Vite fingerprints the woff2 files; unicode-range loads only the subsets in use.
import '@fontsource-variable/montserrat/wght.css';
import '@fontsource-variable/encode-sans/wght.css';
// Before styles/components/*.css, which override it for the inline calendars.
import 'flatpickr/dist/flatpickr.css';
import './styles/components/forms-and-modals.css';
import './styles/components/search-car-detail-reservations.css';
import './styles/components/reservation-chat.css';
import './styles/components/profile.css';
import './styles/components/calendars-and-panels.css';
import './styles/ryden-theme.css';
import './styles/counterparty-profile.css';
import './styles/publish-car-gallery.css';
import App from './App';
import './i18n';

const container = document.getElementById('root');
if (!container) throw new Error('Root container #root not found');

createRoot(container).render(
  <StrictMode>
    <App />
  </StrictMode>,
);
