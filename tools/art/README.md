# Art generators

Both scripts read the free craftpix "Sushi Restaurant" asset kit (`Png` folder)
and write PNGs for the game. Needs Python 3 with Pillow.

```
python -I tools/art/ui_assets.py      <kit>/Png app/src/main/res
python -I tools/art/building_art.py   <kit>/Png app/src/main/res/drawable-nodpi
```

- `ui_assets.py` - city background strip, clouds, title-screen backdrop, and the
  9-patch HUD bars / buttons (`ui_*`).
- `building_art.py` - floor-strip pieces (`bld_*`) and room interiors
  (`room_*`). Room furniture is drawn in code to match the kit's style; edit the
  `bedroom1/2/3`, `lobby`, `bar` functions to change it.
