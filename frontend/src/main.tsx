import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
// Estilos globales: Bootstrap 5 + íconos, luego el tema Ryden (sobrescribe Bootstrap).
// Orden de estilos y scripts globales: importa para la cascada.
import 'bootstrap/dist/css/bootstrap.min.css';
import 'bootstrap-icons/font/bootstrap-icons.css';
// Flatpickr base styles ANTES de styles/components/*.css, que trae los overrides del tema
// Ryden para los calendarios inline (galería de precios por día, días reservados…).
import 'flatpickr/dist/flatpickr.css';
import 'bootstrap/dist/js/bootstrap.bundle.min.js';
import '@fontsource/plus-jakarta-sans/400.css';
import '@fontsource/plus-jakarta-sans/500.css';
import '@fontsource/plus-jakarta-sans/600.css';
import '@fontsource/plus-jakarta-sans/700.css';
import '@fontsource/plus-jakarta-sans/800.css';
import '@fontsource/inter/400.css';
import '@fontsource/inter/500.css';
import '@fontsource/inter/600.css';
import '@fontsource/inter/700.css';
import './styles/components/forms-and-modals.css';
import './styles/components/car-card.css';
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
