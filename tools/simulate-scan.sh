#!/usr/bin/env bash
# Sends a fake Zebra DataWedge scan to Parsley over adb (emulator or any phone), using the same
# broadcast DataWedge sends: action com.example.gs1buffer.SCAN, extras data_string + label_type,
# limited to the app's package (like DataWedge's "Component information").
#
# Usage:
#   tools/simulate-scan.sh [-s SERIAL] [-t LABEL_TYPE] [-r] "DATA" ["DATA" ...]
#
#   DATA   Scan content. Write the GS1 separator as [GS]; it is sent as a real ASCII 29
#          character, exactly like DataWedge does. Use -r to send the text "[GS]" literally.
#   -t     Label type (default LABEL-TYPE-GS1-DATAMATRIX). Use "" to send none.
#   -s     adb device serial, when more than one device/emulator is connected.
#
# Examples:
#   tools/simulate-scan.sh '010404950021766810502537158[GS]1730090111250910'
#   tools/simulate-scan.sh '0104049500217668' '3103000123' # two separate scans
#   tools/simulate-scan.sh -t LABEL-TYPE-EAN13 8594001234561
#   adb logcat -s DataWedgeScanReceiver   # watch what the app received
set -euo pipefail

PKG=com.example.gs1buffer           # applicationId (unchanged by the Parsley rename)
ACTION=com.example.gs1buffer.SCAN   # SettingsStore.DEFAULT_ACTION
LABEL=LABEL-TYPE-GS1-DATAMATRIX
ADB=(adb)
RAW_GS=

while getopts "s:t:rh" opt; do
  case $opt in
    s) ADB=(adb -s "$OPTARG") ;;
    t) LABEL=$OPTARG ;;
    r) RAW_GS=1 ;;
    *) sed -n '2,20p' "$0"; exit 1 ;;
  esac
done
shift $((OPTIND - 1))
[[ $# -ge 1 ]] || { sed -n '2,20p' "$0"; exit 1; }

# Quote for the device shell: wrap in '...' and escape embedded single quotes.
q() { printf "'%s'" "${1//"'"/"'\\''"}"; }

for data in "$@"; do
  [[ -n $RAW_GS ]] || data=${data//"[GS]"/$'\x1d'}
  cmd="am broadcast -a $ACTION -p $PKG --es com.symbol.datawedge.data_string $(q "$data")"
  [[ -z $LABEL ]] || cmd+=" --es com.symbol.datawedge.label_type $(q "$LABEL")"
  printf 'scan: %s\n' "${data//$'\x1d'/<GS>}"
  "${ADB[@]}" shell "$cmd"
done
