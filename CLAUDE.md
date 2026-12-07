# CommitWise

Project rules for AI coding agents. Follow these on every task in this repository.

## Anti-Slop Design Guidelines

This project uses the [antislop](https://github.com/miqdadbadjuber/anti-slop) skill system, installed at [.agents/skills/](/.agents/skills/). The rules below bind all frontend UI work in this project to that system.

### Skill routing

When a task creates or modifies frontend UI, read and invoke the relevant installed skill before writing any UI code. Referencing a skill by name is not applying it: actually read its `SKILL.md` first.

| Task type | Skill to load (read `SKILL.md` at these paths) |
|---|---|
| Core filter: purpose test, rule tiers, Delivery Gate, liveliness dials | `.agents/skills/antislop/SKILL.md` |
| UI, visual, layout, color, components, motion, page performance | `.agents/skills/antislop-ui/SKILL.md` |
| Responsive layout, breakpoints, mobile reflow, tap targets | `.agents/skills/antislop-layoutmobile/SKILL.md` |
| Accessibility: contrast, keyboard, focus, states, affordances | `.agents/skills/antislop-human/SKILL.md` |
| Headlines, CTAs, tone, anti-AI writing, markdown hygiene | `.agents/skills/antislop-copywriting/SKILL.md` |
| Code comment hygiene | `.agents/skills/antislop-code/SKILL.md` |
| Pixel clone or measured design spec from a reference | `.agents/skills/antislop-pixel/SKILL.md` |

Every UI task loads `antislop` (core) plus the specialized skill for its concern; the core's Delivery Gate is mandatory before any UI is delivered. Resolve the usage mode (during/after) per the core's "Two Usage Modes" section before starting.

### Design requirements

1. Always follow the relevant installed anti-slop skills when creating or modifying frontend UI. The core rules (R-01 to R-40), the Delivery Gate, and the skill checklists are binding for this project.
2. Read and invoke the relevant skill when appropriate. Do not assume that mentioning a skill means it has been applied: open the `SKILL.md`, run its checklist, and report the Delivery Gate results with evidence.
3. Avoid generic AI-generated designs and repetitive dashboard templates: no default sidebar plus stat-cards plus chart plus table shells, no bento grids, no hero-plus-three-cards landing patterns, no "How It Works" in three steps by default.
4. Establish a distinctive visual identity appropriate for CommitWise and its target users. Direction comes from `DESIGN.md` or from the user; before building UI without direction, ask for it, or label the result a draft without direction (core rule R-37).
5. Pay attention to typography, spacing, alignment, hierarchy, proportions, and visual consistency: every choice needs a written one-line reason (core rule R-31).
6. Avoid unnecessary gradients, excessive rounded cards, glassmorphism, excessive shadows, decorative elements, and meaningless charts. These techniques are allowed only with a stated purpose within their dose caps (R-01, R-10 to R-14, R-19, R-22).
7. Every component must serve a clear functional or visual purpose. Buttons do things, nav links go somewhere real, sections exist because the content needs them (R-24, R-26, C-3).
8. Prioritise usability, accessibility, and responsive layouts: WCAG AA contrast computed not eyeballed (R-25), keyboard operability (R-32), semantics and affordances (R-39), empty/loading/error states (R-27), mobile reflow with zero horizontal overflow (R-03).
9. Maintain a consistent design system across all pages: one palette of 2-3 core colors plus one accent, a deliberate type scale, and a defined spacing and radius system (R-11, R-29).
10. Review the finished UI critically and improve anything that looks generic, repetitive, or poorly designed, then re-run the Delivery Gate. A design is done only when it passes every applicable gate item.

### Boundaries

- Reference the skills by path as shown above; never copy their contents into this file.
- Do not modify or delete the files under `.agents/skills/`.
- The skills apply to UI, copy, code comments, and reviews of those. Backend, data, infrastructure, and test-only work is out of scope.
