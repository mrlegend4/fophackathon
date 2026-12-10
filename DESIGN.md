---
name: CommitWise
description: Commitments-first money clarity for young Malaysian salaried workers â€” every number auditable.
colors:
  brand: "#1D4E89"
  brand-deep: "#123B66"
  hero-gradient: "#1D4E89 to #123B66, 135deg"
  info-surface: "#E8F0FA"
  info-surface-border: "#C9DCF0"
  indigo: "#635BFF"
  indigo-hover: "#5851DB"
  indigo-pressed: "#4F46C4"
  navy: "#0A2540"
  muted: "#4F5B76"
  slate-body: "#425466"
  surface: "#FFFFFF"
  canvas: "#F7F8FA"
  faint: "#F6F9FC"
  line: "#E3E8EE"
  line-strong: "#D5DAE2"
  success: "#0E9F6E"
  success-deep: "#0B7A57"
  success-text: "#0E6E3C"
  warning: "#D97706"
  warning-deep: "#92400E"
  danger: "#CD3D64"
  notification: "#E25950"
typography:
  display:
    fontFamily: "-apple-system, BlinkMacSystemFont, Segoe UI, Roboto, Helvetica Neue, Arial, sans-serif"
    fontSize: "48px"
    fontWeight: 700
    lineHeight: 1
    letterSpacing: "-0.025em"
  headline:
    fontFamily: "-apple-system, BlinkMacSystemFont, Segoe UI, Roboto, Helvetica Neue, Arial, sans-serif"
    fontSize: "24px"
    fontWeight: 700
    lineHeight: 1.2
    letterSpacing: "-0.025em"
  title:
    fontFamily: "-apple-system, BlinkMacSystemFont, Segoe UI, Roboto, Helvetica Neue, Arial, sans-serif"
    fontSize: "18px"
    fontWeight: 600
    lineHeight: 1.3
  title-large:
    fontFamily: "-apple-system, BlinkMacSystemFont, Segoe UI, Roboto, Helvetica Neue, Arial, sans-serif"
    fontSize: "32px"
    fontWeight: 700
    lineHeight: 1
    letterSpacing: "-0.025em"
  body:
    fontFamily: "-apple-system, BlinkMacSystemFont, Segoe UI, Roboto, Helvetica Neue, Arial, sans-serif"
    fontSize: "14px"
    fontWeight: 400
    lineHeight: 1.5
  body-large:
    fontFamily: "-apple-system, BlinkMacSystemFont, Segoe UI, Roboto, Helvetica Neue, Arial, sans-serif"
    fontSize: "16px"
    fontWeight: 400
    lineHeight: 1.5
  label:
    fontFamily: "-apple-system, BlinkMacSystemFont, Segoe UI, Roboto, Helvetica Neue, Arial, sans-serif"
    fontSize: "12px"
    fontWeight: 600
    lineHeight: 1.4
    letterSpacing: "0.08em"
  label-nav:
    fontFamily: "-apple-system, BlinkMacSystemFont, Segoe UI, Roboto, Helvetica Neue, Arial, sans-serif"
    fontSize: "11px"
    fontWeight: 500
    lineHeight: 1
rounded:
  sm: "6px"
  md: "8px"
  lg: "12px"
  xl: "16px"
  full: "9999px"
components:
  button-primary:
    backgroundColor: "{colors.indigo}"
    textColor: "{colors.surface}"
    rounded: "{rounded.md}"
    padding: "0 16px"
    height: "36px"
  button-primary-hover:
    backgroundColor: "{colors.indigo-hover}"
  button-primary-active:
    backgroundColor: "{colors.indigo-pressed}"
  button-primary-disabled:
    backgroundColor: "#8E8AF5"
  button-secondary:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.navy}"
    rounded: "{rounded.md}"
    padding: "0 16px"
    height: "36px"
  button-ghost:
    backgroundColor: "transparent"
    textColor: "{colors.navy}"
    rounded: "{rounded.md}"
    padding: "0 16px"
    height: "36px"
  button-danger:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.danger}"
    rounded: "{rounded.md}"
    padding: "0 16px"
    height: "36px"
  card:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.navy}"
    rounded: "{rounded.xl}"
    padding: "20px 24px"
  chip-filter:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.muted}"
    rounded: "{rounded.full}"
    padding: "0 14px"
    height: "32px"
---

# Design System: CommitWise

## Overview

**Creative North Star: "The Ledger You Can Trust"**

CommitWise is precise, grounded, and quietly confident. Every number on screen is auditable â€” tabular figures, exact RM values, and a paper-and-ink materiality borrowed from a well-run bank statement rather than a game. The system runs on a single indigo accent against deep navy text on an off-white canvas; there is no second voice competing for attention. Density is comfortable but never sparse: information earns its space, and whitespace separates decisions instead of decorating them.

The surface philosophy is tonal and flat. Depth comes from hairline borders, background steps from canvas to surface to faint, and â€” for floating overlays only â€” a single soft shadow. Cards sit *on* the canvas, held by 1px lines; nothing floats at rest. Motion is color-only state transitions, unhurried and precise: hover shifts a background or border, focus draws the 2px indigo outline, disabled desaturates. No transforms, no theatrics.

The visual anti-reference is explicit and binding: CommitWise must never look like a gamified money app (mascots, badges, confetti, coins), a neon crypto dashboard, a dense trading terminal, a generic glassmorphic AI SaaS panel, or a cheap e-wallet promo. Excessive pale-blue surfaces, unnecessary shadows, decorative icons, and whitespace that hurts information density are all out.

**Key Characteristics:**
- Single indigo accent (#635BFF) on navy text; color is a decision signal, not decoration
- Tonal-and-flat depth: hairline borders and background steps, one shadow for overlays only
- Tabular numbers everywhere money appears â€” amounts are always auditable
- 36px minimum touch targets, 8px button radius, 16px card radius â€” precision over softness
- System font stack; weight and size carry hierarchy, never novel typefaces

## Colors

A restrained, banker-grade palette: one accent, one ink, and a quiet warm-gray paper system.

### Primary
- **Quiet Indigo** (#635BFF): The only accent. Primary actions (Connect, Confirm, Sync), active nav states, focus rings, and interactive emphasis. Used sparingly â€” a CommitWise screen at rest is mostly ink on paper with one indigo decision point. Hover deepens to #5851DB, pressed to #4F46C4; disabled is the same hue at 50% (#8E8AF5).

### Secondary
- **Trust Green** family: #0E9F6E (10% tint backgrounds), #0B7A57 / #0E6E3C (text). Positive verdicts â€” "Can buy", income, safe outcomes. Paired as tint-plus-deep-text, never as solid fills.
- **Caution Amber** family: #D97706 (10% tint), #92400E (text). The "Consider waiting" verdict and mid-range states.
- **Ledger Red** (#CD3D64): The "Not recommended" verdict and destructive actions. Always as a tinted or outlined treatment on white, never a solid red button.

### Neutral
- **Deep Navy** (#0A2540): primary text â€” headlines, amounts, labels. The ink of the ledger.
- **Muted Slate** (#4F5B76): secondary text â€” descriptions, inactive nav, supporting copy.
- **Body Slate** (#425466): long-form body copy in cards and empty states.
- **Surface White** (#FFFFFF): cards, sheets, inputs, nav bars.
- **Canvas** (#F7F8FA): the page background â€” a cool off-white one step below surface.
- **Faint** (#F6F9FC): hover fills on ghost elements and quiet inset zones.
- **Hairline** (#E3E8EE): default 1px borders and dividers.
- **Strong Hairline** (#D5DAE2): borders on secondary/outline buttons and inputs.
- **Notification Red** (#E25950): the header bell's unread dot only.

### Named Rules
**The Single Gradient Rule.** The navy hero gradient (#1D4E89 to #123B66, 135deg) exists on exactly one element per product: the Safe to Spend hero card on Today. White display figures and white/80-90 support text sit on it; nested panels are translucent white strips, never solid fills. No other element gets a gradient.

**The One Accent Rule.** The brand navy (`#1D4E89`, superseding indigo during the Navy Ledger migration) is the only hue allowed to mean "interactive and important" on a resting screen. Status colors (green/amber/red) appear only where a verdict or state genuinely exists, as tint-plus-deep-text. No other accent hues exist in the system.

**The Tint-Not-Fill Rule.** Semantic colors never appear as solid saturated fills. A verdict is a 10% tint background with the deep text tone from the same family (#0E9F6E/10 with #0B7A57, #D97706/10 with #92400E, #CD3D64/10 with #CD3D64).

**The Bank Brand Exception.** Bank and financial-provider logos (Maybank #FABD00, CIMB #ED1C24, Touch 'n Go eWallet #003AB0, DuitNow #0A2540, etc.) keep their real brand colors inside their logo marks only — never as UI accents. Provider colors are identity data, not palette.

## Typography

**Display Font:** System stack â€” `-apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif`
**Body Font:** Same system stack.
**Label/Mono Font:** None distinct; tabular figures (`font-variant-numeric: tabular-nums`) do the numeric work.

**Character:** One voice, native to the platform. Hierarchy is built entirely from weight (400 â†’ 600 â†’ 700), size, and tracking â€” never from a second typeface. Money is always tabular and tightly tracked so columns of RM figures align like a ledger.

### Hierarchy
- **Display** (700, 36â€“48px, line-height 1, tracking -0.025em): the Safe-to-Spend hero number and the largest money figures only â€” one per screen, `tabular-nums`.
- **Headline** (700, 20â€“24px, tracking -0.025em): page titles (`text-xl sm:text-2xl`), consistent across all seven screens.
- **Title Large** (700, 30â€“32px): single-figure emphasis in the Money overview.
- **Title** (600, 16â€“18px): card titles, list-item names, modal headings, balance figures.
- **Body Large** (400, 16px, 1.5): intro copy and empty-state paragraphs.
- **Body** (400, 14px, 1.5): the workhorse â€” descriptions, `dd` values, transaction rows. Max measure ~65â€“75ch within card widths.
- **Label** (600, 12px, tracking 0.08em, uppercase): section eyebrows like "SAFE TO SPEND TODAY" â€” the one sanctioned eyebrow pattern, semantically a `<h2>` heading, not a decorative kicker.
- **Label Nav** (500, 11px): bottom-nav item captions.

### Named Rules
**The Tabular Ledger Rule.** Every monetary figure renders `tabular-nums` with tight tracking. Aligned digits are the product's core trust signal; proportional figures in money contexts are a defect.

**The Single Face Rule.** No additional typefaces, no webfont imports. The system stack is the voice; expressing hierarchy through a new font is a redesign, not a refinement.

## Layout

Desktop-first responsive with a mobile floor. The app shell is a sticky top header (56px, white/95 with backdrop blur, hairline bottom border) plus desktop inline nav at â‰¥768px and a fixed 5-tab bottom nav below it (56px rows, safe-area padded). Content is a centered `max-w-5xl` column (padding 16px mobile, 32px â‰¥640px), page heading first (`text-xl sm:text-2xl`), then content.

The Today dashboard is the only asymmetric grid: a 2-column split at â‰¥1024px (`lg:grid-cols-3` with a 2-span hero column and a 1-span rail for payday + upcoming commitments), stacked single-column below. Every other page is a single-column card stack. Spacing rhythm is 16px gaps mobile / 20px â‰¥640px between cards (`gap-4 lg:gap-5`); within cards 20px padding mobile / 24px â‰¥640px. List rows use 14px vertical padding with 12â€“14px gaps.

**Density doctrine:** comfortable, not sparse. Whitespace separates decision groups; it never pads a screen to look minimal. Every screen answers its one question, then stops.

## Elevation & Depth

Tonal and flat, by rule. Depth is conveyed by the canvas â†’ surface â†’ faint background steps and hairline borders. At rest, no element casts a shadow; cards sit on the canvas held by their 1px `line` border.

### Shadow Vocabulary
- **Overlay lift** (`box-shadow` at the `shadow-lg` scale, e.g. `0 10px 15px -3px rgba(10,37,64,0.1)`-class soft navy-tinted blur): modals and floating sheets only â€” elements genuinely detached from the page. This is the only shadow in the system.

### Named Rules
**The Floating-Only Shadow Rule.** If an element is not a floating overlay, it gets no shadow. Hover states change background or border color; they never add elevation to cards or rows.

## Shapes

Rounded but precise â€” the softness never exceeds "approachable banker." Buttons and inputs: 8px (`rounded-md`). Cards, modals, and sheet-like containers: 16px (`rounded-xl`; mobile sheets use top-only rounding, `rounded-t-xl`). Filter chips and pills: fully rounded (`rounded-full`, 32px height). Icons: 14â€“20px, consistent 2px-class stroke from the authored SVG set. The logo mark is the one custom silhouette: an indigo hexagonal clip with the white "C" â€” the only geometric brand gesture allowed.

## Components

### Buttons
- **Shape:** 8px radius (rounded-md), 36px minimum height, 16px horizontal padding, 14px/600 text
- **Primary:** indigo #635BFF fill, white text; hover #5851DB, active #4F46C4, disabled 50% indigo with `pointer-events-none`. Transparent border reserved for focus.
- **Secondary (default):** white fill, navy text, 1px strong-hairline border; hover fills faint, active fills line.
- **Ghost:** transparent, navy text; hover fills faint, active fills line.
- **Danger:** white fill, #CD3D64 text, strong-hairline border; hover tints 5% red and 30% red border.
- **Focus (all):** `outline: 2px solid #635BFF; outline-offset: 2px` via `focus-visible` only. Transitions are `transition-colors` â€” color and border only.
- **Sync variant:** primary-styled with a 14px spin-animated refresh icon (the one sanctioned animation).

### Chips
- **Filter chip:** pill (`rounded-full`), 32px min-height, 14px horizontal padding, 12px/600 text. Unselected: white, strong-hairline border, muted text, hover fills faint and shifts text to navy. Amount chips add `tabular-nums`. Selected state: indigo border and indigo text (via hover-tier styles).
- **Status badge:** tint-plus-deep-text per the Tint-Not-Fill Rule (e.g. `bg-[#0E9F6E]/10 text-[#0B7A57]`), 12px/600.

### Cards / Containers
- **Corner:** 16px (rounded-xl); mobile bottom sheets top-only
- **Background:** surface white on canvas
- **Shadow:** none at rest â€” see Elevation
- **Border:** 1px hairline #E3E8EE
- **Padding:** 20px mobile / 24px â‰¥640px
- Empty states inside cards are honest: an explanation and one primary action, never fabricated figures

### Inputs / Fields
- **Style:** white, 1px strong-hairline border, 12px radius (rounded-lg), 40px min-height, 14px text with `tabular-nums`, placeholder in muted
- **Focus:** border shifts to indigo plus `outline: 2px solid #635BFF; offset 1px`
- **Error:** red text messages below the field; the field border follows

### Navigation
- **Desktop header:** inline links, 36px min-height, 8px radius, 14px/500; active = indigo-tinted fill (10%) + pressed-indigo text with `aria-current="page"`; inactive = muted, hover fills faint
- **Mobile bottom nav:** fixed, white, top hairline, 5 equal columns, 56px rows, 20px icons + 11px labels; active = indigo, inactive = muted
- **Focus:** same 2px indigo outline on all nav targets

### Signature: the money figure
The distinctive primitive is not a component class but a discipline: every amount â€” balances, instalments, safe-to-spend, transaction rows â€” renders as `tabular-nums` in navy, weight scaled to its role (600 at 14px in rows, 700 at 20â€“48px for heroes), tracking tight. This is CommitWise's trust gesture, and it is what makes the app read as a ledger rather than a dashboard.

### Modal
Centered (mobile: bottom sheet) on a 40% navy scrim; white, 16px radius (top-only on mobile), strong soft shadow, focus-trapped with Escape + tab cycling and focus restoration. Max 92dvh, scrollable, max-w-md.

## Do's and Don'ts

### Do:
- **Do** use indigo for exactly one primary action per view; let everything else be ink-on-paper.
- **Do** render every monetary figure with `tabular-nums` and tight tracking â€” the aligned column is the trust signal.
- **Do** convey verdicts and states as 10% tint backgrounds with deep-tone text from the same family.
- **Do** keep all interactive targets â‰¥36px (rows â‰¥44px where lists are dense) with the 2px indigo `focus-visible` outline.
- **Do** use hairline borders and canvas/surface/faint steps for depth; reserve the single soft shadow for floating overlays.
- **Do** label data provenance honestly â€” live vs mock is a UI state, not a footnote.
- **Do** keep page titles at `text-xl sm:text-2xl` bold tracking-tight navy, identical across screens.

### Don't:
- **Don't** add shadows, gradients, glow, glassmorphism, or blur to resting elements â€” the anti-reference list is binding.
- **Don't** use decorative iconography, mascots, badges, confetti, coins, or reward visuals anywhere.
- **Don't** introduce a second accent hue, gradient text, or saturated status fills.
- **Don't** ship proportional (non-tabular) figures in any money context.
- **Don't** replace the system font stack with a display or webfont.
- **Don't** add pale-blue surfaces beyond `faint`, or whitespace that reduces information density on decision screens.
- **Don't** use a modal for tasks that need neither interruption nor protected focus.
