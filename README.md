# GS1 Buffer for Zebra TC22

Android app for buffering GS1 DataMatrix scans from **Zebra DataWedge**, viewing them as a persistent list, adding optional notes, and exporting/sharing them as CSV.

Built for **simple warehouse / production / traceability workflows** where the important path is:

**scan → review → store → export/share**

---

## Features

### Scanning
- Receives barcode scans from **Zebra DataWedge**
- Uses **Intent Output** (not CameraX)
- Works with **GS1 DataMatrix**
- Supports scans with:
  - plain GS1 element strings
  - visible `[GS]` / `<GS>` separators
  - parenthesized GS1 format like `(01)...(17)...`
  - extra scanner/device prefixes such as `]d2` or other leading junk
- Handles scans appended as new items in a local buffer

### GS1 Parsing
Parses and stores these AIs:

- **(01)** GTIN
- **(10)** LOT / Batch
- **(11)** Manufacturing / Production date
- **(17)** Expiry date
- **(21)** Serial number

Also:
- stores unknown / extra AIs into `unparsedAIs`
- keeps original raw data
- formats dates from **YYMMDD → YYYY-MM-DD**
- reconstructs a human-readable GS1 code like:

```text
(01)04049500217668(10)502537158(11)250910(17)300901
