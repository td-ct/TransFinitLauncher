# Delphi-Routing: steigrichtige Nachtabfrage

Die zugehörigen App-Änderungen sind ab TransFinitLauncher v0.5.165 enthalten. Für die vollständige Korrektur werden TransFinitLauncher v0.5.165 und Delphi-Routing 0.2.37 zusammen benötigt.

## Ursache

`dfr_near_stops()` sortierte bisher nur nach `walk_min`. Nahe beieinanderliegende Steige haben häufig denselben Gehzeitwert. Bei `Kiel An der Au` sind die Steige `278622` und `306993` nur etwa 17 m voneinander entfernt und haben beide `walk_min=1`. Dadurch lieferte die Nachtabfrage trotz exakter Steigkoordinaten immer denselben Steig und damit nur eine Richtung.

Live reproduziert am 2026-12-27 für den Verkehrstag 2026-12-26:

- Am Startbahnhof Kiel Rungholtplatz waren die N22-Fahrten nach Klausdorf Ritzebeker Weg um 24:36, 25:36, 26:36 und 27:31 vorhanden.
- An der Au entsprechen diese den Abfahrten 00:40, 01:40, 02:40 und 03:35 am 2026-12-27.
- Die bisherige Abfrage an beiden An-der-Au-Koordinaten lieferte stattdessen nur N22 Richtung Kiel Rungholtplatz.

## Erforderliche Änderung in `delfirouting.php`

### 1. Version erhöhen

```php
const DFR_V = 'delfirouting 0.2.37';
```

Zuvor war hier `delfirouting 0.2.36` eingetragen. Die Versionserhöhung macht den neuen Stand in der Antwort sichtbar und invalidiert auch alte Routing-Ergebniscaches.

### 2. Nahe Haltestellen zusätzlich nach Distanz sortieren

In `dfr_near_stops()` diese Zeile:

```php
usort($out, fn($a, $b) => $a[3] <=> $b[3]);
```

durch diese Zeile ersetzen:

```php
usort($out, fn($a, $b) => [$a[3], $a[2], $a[0]] <=> [$b[3], $b[2], $b[0]]);
```

Die Sortierschlüssel sind damit `walk_min`, danach die echte Distanz in Metern und schließlich die Stop-Nr. als deterministischer Tie-Breaker. Bei einer exakten Steigkoordinate hat der richtige Steig Distanz 0 und wird daher vor einem anderen Steig mit gleicher Gehzeit einsortiert.

## Aktivieren und prüfen

```bash
php -l delfirouting.php
```

Es ist weder `import=1` noch `relbl=1` erforderlich: Der Fahrplanindex und die Routennummern-Daten bleiben unverändert. Nach dem Einspielen muss die Antwort `"v": "delfirouting 0.2.37"` melden.

Die folgenden beiden Aufrufe verwenden den reproduzierten Verkehrstag 2026-12-26:

```bash
curl -fsSL 'https://pixcaelium.timo-damm.de/apps/citysurfers/delfirouting.php?dep=54.35518,10.07141&t=24:00&dur=360&limit=200&day=20261226&trainNumbers=1&routeNumbers=1'

curl -fsSL 'https://pixcaelium.timo-damm.de/apps/citysurfers/delfirouting.php?dep=54.35522,10.07167&t=24:00&dur=360&limit=200&day=20261226&trainNumbers=1&routeNumbers=1'
```

Erwartetes Ergebnis:

- Der erste Aufruf wählt Stop-Nr. `278622` und enthält N22 Richtung Kiel Rungholtplatz.
- Der zweite Aufruf wählt Stop-Nr. `306993` und enthält mindestens die vier N22-Fahrten Richtung Klausdorf Ritzebeker Weg mit `depMin` 1480, 1540, 1600 und 1655 sowie den Trips 3344584, 3344586, 3344588 und 3344590.
- In TransFinitLauncher erscheinen für Sonntag anschließend 00:40, 01:40, 02:40, 03:35 und 23:40.
