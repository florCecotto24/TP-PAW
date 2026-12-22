import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
// Estilos globales: Bootstrap 5 + íconos, luego el tema Ryden (sobrescribe Bootstrap).
// Orden de estilos y scripts globales: importa para la cascada.
import 'bootstrap/dist/css/bootstrap.min.css';
// The build trims this sheet to the bi-* names written whole in src (build/bootstrapIconsSubset.ts).
import 'bootstrap-icons/font/bootstrap-icons.css';
// Self-hosted variable fonts: Vite fingerprints the woff2 files; unicode-range loads only the subsets in use.
import '@fontsource-variable/montserrat/wght.css';
import '@fontsource-variable/encode-sans/wght.css';
// Flatpickr base styles ANTES de styles/components/*.css, que trae los overrides del tema
// Ryden para los calendarios inline (galería de precios por día, días reservados…).
import 'flatpickr/dist/flatpickr.css';
import 'bootstrap/dist/js/bootstrap.bundle.min.js';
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
