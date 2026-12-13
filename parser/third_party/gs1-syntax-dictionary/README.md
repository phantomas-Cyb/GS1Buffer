# GS1 Barcode Syntax Dictionary (vendored)

`parser/src/main/resources/com/example/parsley/gs1/gs1-syntax-dictionary.txt` is an unmodified
copy of the GS1 Barcode Syntax Dictionary, read at runtime by `Gs1Dictionary`.

- Source: https://github.com/gs1/gs1-syntax-dictionary
- Release tag: `2026-01-27`
- SHA-256: `6461ece7c03420fb27a3f18163ef9a08694aa4bb2491dea25f63bcdf22451a99`
- Licence: Apache License 2.0 (copy in `LICENSE` next to this file; the notice is also in the
  file header). Copyright BWIPP project, Zint project, GS1 AISBL.

Check-pair (`csumalpha`) test vectors in `Gs1CheckDigitsTest` are taken from GS1's reference
linter `lint_csumalpha.c` (https://github.com/gs1/gs1-syntax-engine, Apache 2.0).

## Updating

1. Download `gs1-syntax-dictionary.txt` from the newest release tag (not `main`).
2. Replace the resource file, update the tag and SHA-256 above.
3. Run `./gradlew :parser:test`. `Gs1DictionaryTest` fails if a line no longer parses.

The app never downloads anything; the file only changes when a developer updates it.
