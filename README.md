# Parsley (formerly GS1 Buffer) for Zebra TC22

> [!CAUTION]
> This app was made to be as simple as possible. That’s also why it kind of sucks.
>Feel free to modify it however you like. It exists because most Google Play apps are either paid or stuffed with ads until they’re unusable.
>**If you turn this into a commercial product, congratulations—you’ve become part of the problem.**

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
- formats dates from **YYMMDD → YYYY-MM-DD**
- reconstructs a human-readable GS1 code like:

```text
(01)04049500217668(10)502537158(11)250910(17)300901

---

## Testing without a Zebra device

`tools/simulate-scan.sh` sends the same broadcast DataWedge sends, so any emulator or phone works:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
tools/simulate-scan.sh '010404950021766810502537158[GS]1730090111250910'   # [GS] is sent as real ASCII 29
tools/simulate-scan.sh -t LABEL-TYPE-EAN13 8594001234561                    # other label types
tools/simulate-scan.sh -t LABEL-TYPE-CODE39 '+A123BJC5D6E71G' '+$$52001510X3GD'  # HIBC primary + secondary (one item)
adb logcat -s DataWedgeScanReceiver                                          # see what arrived
```
