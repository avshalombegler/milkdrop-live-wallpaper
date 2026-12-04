# Isosceles Mashups 2024

Presets by Jason Fletcher (Isosceles), released for free on his Patreon
("PACK ⬕ NestDrop Goodies Part 2", 986 presets: 829 of his preset mashups and
157 recent favorites from the MilkDrop forum). The pack is not on GitHub, so the
CI build cannot download it; this filtered copy is committed instead.

MilkDrop presets are almost never released under a specific license; like the
projectM Cream of the Crop repository, this project treats freely released
presets as public domain. Any author who wants a preset removed can open an
issue and it will be removed from future builds.

## What was changed

- **Kept:** 943 `.milk` files (unchanged). None of them is in Cream of the Crop.
- **Removed:** the 43 presets listed in `excluded.txt`. They sample textures that
  are in neither this pack nor the standard texture pack
  (`shub1`, `rose`, `colors3`, `suff5`).
- **Removed:** the NestDrop preview JPGs (not used by projectM).
- **Textures:** only the 8 the presets need that the standard pack lacks:
  `kruegerrand`, `lavatex`, `Pattern_010`, `Pattern_041` from this pack and
  `MilkDrop3_017`, `MilkDrop3_022`, `Pattern_015`, `Pattern_040` from other packs.

`scripts/fetch_presets.sh` copies them into the app assets as the category
"Isosceles Mashups 2024".
