---
name: Hisaab Kitaab
description: Colour islands on calm water; one soft shape, one lively typeface, one margin.
colors:
  water: "#D8F1F8"
  ink: "#12302B"
  land: "#8FE06A"
  yellow: "#FFE14A"
  coral: "#FF8063"
  blue: "#5FB6FF"
  lilac: "#E3C2FF"
  peach: "#FFB3A1"
  white: "#FFFFFF"
  primary: "#17603A"
  night-water: "#0C2733"
typography:
  family: Bricolage Grotesque
---

# Design

Colours live in `core/ui/Theme.kt`, shapes in `core/ui/Island.kt`, shared pieces in `feature/Kit.kt`.

## Islands
The main figure of a page sits on one island that runs off both sides of the screen. One island per page. Its colour says where you are: green for Home and funds, lilac for Wallets and events, blue for Insights, the monthly review and people, and an account's own colour on its page.

A new entry rises from the bottom as an island of its own: yellow for an expense, green for income, lilac for a transfer. It holds the amount, one row of white chips, one row of choices and the number keys. Everything else waits behind Details.

## Stones
Soft, slightly uneven shapes that start a row or act as a shortcut. Colour follows meaning and never changes with position: green for money in and coral for money spent, here and in every bar; yellow for cash and adding; lilac for transfers, card payments and wallets; peach for cards and money held for others; blue for people and time. Outside entries and bars, coral also marks what needs attention or cannot be undone, always with words.

## Layout
- One side margin, 24 dp. Text beside a stone starts at 84 dp. Amounts end on the right margin.
- One main button per page at full width. Other actions come in equal pairs.
- Rows are at least 62 dp high; anything tappable is at least 48 dp.

## Type
Bricolage Grotesque, bundled under the Open Font License. Figures are aligned (`tnum`) and bold. Lists leave out "Rs."; screen readers still hear it. Large figures shrink to fit and never wrap.

## Dark mode
The island and stones keep their brightness; the water turns to night. Island glow is the default, and five other night colours can be chosen in Settings.

## Rules
- Hidden amounts are absent for screen readers too.
- Colour is never the only signal.
- Text above 1.3x stacks buttons and columns.
- Motion shows change only: the month path filling, and the island opening.
