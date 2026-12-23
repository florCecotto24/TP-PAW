/**
 * Context path of the WAR without the trailing slash: `/paw-2026a-08` in a build, usually empty in `npm run dev`. Vite sets
 * {@link import.meta.env.BASE_URL} from the `base` of the build.
 */
export function appBasePath(): string {
  const base = import.meta.env.BASE_URL;
  if (!base || base === '/') {
    return '';
  }
  return base.endsWith('/') ? base.slice(0, -1) : base;
}
