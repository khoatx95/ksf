import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

// The factory serves the built files under /console/.
export default defineConfig({
  base: '/console/',
  plugins: [react()],
  build: { outDir: 'dist', assetsInlineLimit: 0 },
  server: { proxy: { '/v1': 'http://localhost:18100', '/console/config.json': 'http://localhost:18100' } },
});
