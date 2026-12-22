#!/bin/bash
# Prova del blocco link nel browser integrato, su una pagina locale con link, redirect via script, popup, annuncio, iframe con video e select.
mkdir -p shots; OUT=shots/webtest.txt; : > $OUT
shot(){ adb exec-out screencap -p > "shots/$1.png"; }
check(){ # $1 etichetta, $2 testo atteso presente (+) o assente (-)
  T=$(python3 scripts/uitext.py); echo "TESTI: $T" >> $OUT
  if [ "$2" = "+" ]; then echo "$T" | grep -q "$3" && echo "OK   $1" >> $OUT || echo "FAIL $1" >> $OUT
  else echo "$T" | grep -q "$3" && echo "FAIL $1" >> $OUT || echo "OK   $1" >> $OUT; fi
}
adb shell am force-stop app.m3uvod
adb shell am start -n app.m3uvod/.MainActivity --es open_url http://10.0.2.2:8000/test.html --ez link_lock true; sleep 8
check "redirect via script ignorato (3s)" + "PAGINA PROVA"; shot 8_web_bloccato
python3 scripts/tap.py "Link esterno"; sleep 2; check "link bloccato" + "PAGINA PROVA"
python3 scripts/tap.py "Apri popup"; sleep 2; check "popup bloccato" + "PAGINA PROVA"
python3 scripts/tap.py "Annuncio finto"; sleep 1; check "annuncio non cliccabile" - "ANNUNCIO-CLICCATO"
python3 scripts/tap.py "Scelta A"; sleep 1; python3 scripts/tap.py "Scelta B"; sleep 1; check "select utilizzabile" + "SELECT=b"; shot 9_web_select_video
python3 scripts/tap.py "Blocca link"; sleep 1
python3 scripts/tap.py "Link esterno"; sleep 3; check "senza blocco il link funziona" + "ALTRA PAGINA"; shot 10_web_sbloccato
cat $OUT
