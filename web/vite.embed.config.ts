/**
 * The embeddable map (embed.html, src/embed), built on its own after the app,
 * into the same dist.
 *
 * Its own build so that `@/router` can resolve to the embed's router
 * (src/embed/router.ts): shared code imports the app's router, which imports
 * every view, and in one build with the app the embed would load all of it.
 * Without the PWA plugin: the embed is not part of the installable app, and
 * the service worker leaves it alone.
 */
import path from 'node:path'
import { defineConfig, mergeConfig, type PluginOption, type UserConfig } from 'vite'
import base from './vite.config'

const { plugins, resolve, build, ...rest } = base as UserConfig

const notPwa = (p: PluginOption): boolean => {
  if (Array.isArray(p)) return true
  const name = (p as { name?: string } | null)?.name ?? ''
  return !name.startsWith('vite-plugin-pwa')
}

export default defineConfig(
  mergeConfig(rest, {
    plugins: (plugins ?? []).flat().filter(notPwa),
    resolve: {
      ...resolve,
      alias: [
        { find: /^@\/router$/, replacement: path.resolve(__dirname, 'src/embed/router.ts') },
        ...Object.entries((resolve?.alias as Record<string, string>) ?? {}).map(([find, replacement]) => ({
          find,
          replacement,
        })),
      ],
    },
    build: {
      ...build,
      emptyOutDir: false,
      rollupOptions: {
        ...build?.rollupOptions,
        input: { embed: path.resolve(__dirname, 'embed.html') },
      },
    },
  }),
)
