# Local AI skills — UI / Design / Mobile / Android

All skills in this folder were downloaded **from GitHub only** (source ZIP archives via
`codeload.github.com`), on 2026-11-28, for use while building BuffoMusic.
Nothing was written outside the project root.

**156 `SKILL.md` files across 9 collections.**

| Folder | GitHub source | Skill files | Focus |
|---|---|---:|---|
| `mobile-design-skills/` | [ivan-magda/mobile-design-skills](https://github.com/ivan-magda/mobile-design-skills) | 2 | iOS 26 Liquid Glass + Android 16 Material 3 Expressive; platform-native UIs |
| `android-compose-design/` | [NI3singh/android-compose-design-skill](https://github.com/NI3singh/android-compose-design-skill) | 1 | Distinctive Jetpack Compose UI, escaping "generic AI" Material defaults |
| `android-design-skills/` | [tawhidmonowar/android-design-skills](https://github.com/tawhidmonowar/android-design-skills) | 11 | Compose layout: spacing, alignment, adaptive/edge-to-edge, lists, forms, states |
| `mobile-design/` | [RubenGlez/mobile-design](https://github.com/RubenGlez/mobile-design) | 1 | Platform-neutral mobile design: shape/design/critique/refine/harden/adapt modes |
| `android-design/` | [allexp1/android-design](https://github.com/allexp1/android-design) | 1 | Android 17 / Material 3 Expressive guidance and reasoning |
| `material-3-expressive/` | [dinoy-raj/material-3-expressive-skill](https://github.com/dinoy-raj/material-3-expressive-skill) | 1 | M3 Expressive tokens, Compose theme, components, motion, guidelines |
| `unslop-anything/` | [Pacheche/unslop-anything](https://github.com/Pacheche/unslop-anything) | 1 | Removing AI-slop from web/app/mobile UI and visual design |
| `android-agent-skills/` | [piyushverma0/android-agent-skills](https://github.com/piyushverma0/android-agent-skills) | 27 | Android engineering + design: compose-ui, material3, adaptive-ui, design-system, compose-navigation, hilt, room, etc. |
| `designer-skills/` | [Owl-Listener/designer-skills](https://github.com/Owl-Listener/designer-skills) | 111 | Broad design collection: ui-design, interaction, visual-critique, design-systems, research, UX strategy |

## How to use

- These are standard Agent Skills: an agent reads a folder's `SKILL.md`, then pulls in the
  referenced files in that folder as needed. Keep each folder intact.
- Nothing here is auto-loaded by the current harness. Copy/point your agent at the relevant
  folder (e.g. into `.claude/skills/`, `.agents/skills/`, or your tool's skill directory),
  or simply read `SKILL.md` directly as design guidance.
- Most directly useful for BuffoMusic: `mobile-design-skills/mobile-design-android`,
  `android-compose-design`, `android-design-skills`, `material-3-expressive`, and
  `android-agent-skills/skills/{compose-ui,material3,adaptive-ui,design-system}`.

## Notes

- Every collection includes an upstream `LICENSE` file; keep it with the skill when copying.
- One upstream repo used a `CLAUDE.md -> AGENTS.md` symlink; Windows could not recreate the
  symlink, so that single redundant file was removed. All skill content is unaffected.
- No files were run or executed; these are instruction/reference files only.
