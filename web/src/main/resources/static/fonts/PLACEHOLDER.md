# IBM 3270 font

This directory intentionally does not bundle the font binary.

To enable the authentic IBM 3270 terminal font, download the open-source
`3270-Regular.woff2` (or convert the `.ttf`/`.otf` release asset with a tool such as
`fonttools`) from:

https://github.com/rbanffy/3270font/releases

(BSD-3-Clause license) and place it at `static/fonts/3270-Regular.woff2`.

Until that file is present, `terminal.css`'s `@font-face` declaration simply fails to load
and the terminal falls back to `'Courier New', monospace`, which is expected and safe.
