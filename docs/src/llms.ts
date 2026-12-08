// Builds /llms.txt and /llms-full.txt (https://llmstxt.org) from the README and the agent
// skill in the repository, so what coding agents read never drifts from the source docs.
import readme from '../../README.md?raw';
import androidReadme from '../../android/README.md?raw';
import skill from '../../skills/toastkit/SKILL.md?raw';
import api from '../../skills/toastkit/references/api.md?raw';

const repo = 'https://github.com/DavidRicardoWilde/toastkit';
const raw = 'https://raw.githubusercontent.com/DavidRicardoWilde/toastkit/main';
const fallbackSite = 'https://toastkit.studio.gluttongk.com';

const pages: Array<[string, string, string]> = [
  ['Get started', 'get-started', 'Install ToastKit and present a first toast.'],
  ['AI agents', 'ai-agents', 'Let a coding agent add ToastKit to your app.'],
  ['Toast messages', 'toast-messages', 'Statuses, titles, icons and updating a toast in place.'],
  ['Display duration', 'display-duration', 'How long a toast stays, and when the countdown pauses.'],
  ['Gestures & actions', 'gestures-actions', 'Tap, swipe, press and hold, and observing actions.'],
  ['Styles & themes', 'styles-themes', 'The glass style, themes, the plain style and custom styles.'],
  ['Placement & width', 'placement-width', 'Top or bottom, tab bars, obstructions and width.'],
  ['Sizes', 'sizes', 'Compact, regular and large metrics.'],
  ['Dismissing toasts', 'dismissing-toasts', 'Groups, scopes and removal animations.'],
  ['Progress toasts', 'progress-toasts', 'Progress, cancel, retry and results in place.'],
  ['Accessibility', 'accessibility', 'VoiceOver, Reduce Motion, contrast and Dynamic Type.'],
  ['App localization', 'app-localization', 'Built-in labels and your own text.'],
];

/** Drops a Markdown file's YAML front matter. */
const body = (markdown: string) => markdown.replace(/^---\n[\s\S]*?\n---\n+/, '');

export function llmsIndex(site: URL | undefined): string {
  const base = site ?? new URL(fallbackSite);
  const at = (path: string) => new URL(path, base).href;
  return `# ToastKit

> Stacked, swipeable toast notifications and progress toasts for SwiftUI (iOS 17+) and Jetpack Compose (Android 8.0+). Keep one \`ToastCenter\`, attach the stack with \`.toasts(center)\` or \`Toasts(center) { … }\`, and call \`present(...)\`. Swiping deletes or postpones a toast; progress toasts show a bar, offer Cancel, and turn into their result in place.

Install with Swift Package Manager (\`https://github.com/DavidRicardoWilde/toastkit.git\`, \`.upToNextMinor(from: "0.2.0")\`, product \`ToastKit\`). On Android, build it from the repository (\`includeBuild("../toastkit/android")\`, \`io.github.davidricardowilde:toastkit:0.3.0-beta.1\`). Coding agents should read the full guide first; it starts with the rules that avoid the common integration mistakes.

## Guides for agents

- [Full guide in one file](${at('/llms-full.txt')}): the agent skill, its API reference, the README and the Android README, concatenated
- [Agent skill](${raw}/skills/toastkit/SKILL.md): install steps, quick start on both platforms, and pitfalls
- [API reference](${raw}/skills/toastkit/references/api.md): presenting, dismissing, progress, actions, styling, placement, sizes, testing, and the Kotlin spelling
- [README](${raw}/README.md): the complete guide
- [Android README](${raw}/android/README.md): installation, the API side by side, and what differs on Android

## Docs

${pages.map(([label, slug, text]) => `- [${label}](${at(`/${slug}/`)}): ${text}`).join('\n')}

## Optional

- [Source code](${repo})
- [Changelog](${raw}/CHANGELOG.md)
`;
}

export function llmsFull(): string {
  return [
    '# ToastKit: the full guide for coding agents',
    '',
    'This file joins the agent skill (skills/toastkit/SKILL.md), its API reference, the README and the Android README.',
    '',
    body(skill).trim(),
    '',
    body(api).replace(/^# /m, '## ').trim(),
    '',
    '---',
    '',
    readme.trim(),
    '',
    '---',
    '',
    androidReadme.trim(),
    '',
  ].join('\n');
}
