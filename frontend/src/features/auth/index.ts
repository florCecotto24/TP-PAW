// Public barrel of the AUTH feature. The host composes these routes and i18n; the feature
// registers nothing by itself (it does not touch AppRouter or the global i18n).
export { authRoutes } from './routes';
export { authI18n } from './i18n';
export type {
  LoginForm,
  RegisterForm,
  AccountCodeRequest,
  PasswordResetPatch,
  ForgotStep,
} from './types';
