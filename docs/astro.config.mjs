import { defineConfig } from 'astro/config';

export default defineConfig({
  // llms.txt and llms-full.txt read the README and the agent skill from the repository root.
  vite: { server: { fs: { allow: ['..'] } } },
  i18n: {
    locales: ['en', 'zh-cn', 'zh-hant', 'ja', 'ko', 'es'],
    defaultLocale: 'en',
    routing: {
      prefixDefaultLocale: false,
    },
  },
});
