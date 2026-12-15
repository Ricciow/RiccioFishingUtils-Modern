# v1.21.2 - Minor

### Features
- Added support for Minecraft 26.4.

### Changes
- Dropped support for Minecraft 26.1.x.
- Reduced trophy frogs pity to 300
- Expanded the rare drops list

### Fixes
- Fixed Hypixel and Alpha server detection failing when connecting through proxies.
- Fixed !sch and !xph ignoring partial player names.
- Fixed Elementa text bleed patch using atlas padding instead of per-text textures, improving HUD rendering performance.
- Major performance fixes basically, some more on Hud, Item Count, Rendering, Emojis, reducing CPU usage by up to ~90%.
- Added the new fishing baits
- Added more checks for expired cakes.
- Fixed Scuttler Shell rarity displaying as Legendary instead of Mythic.

### Backend
- Optimized emoji matching and rendering to significantly reduce CPU usage and allocations.
