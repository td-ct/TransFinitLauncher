# GeoNames offline catalogs

`DE.txt` is the unchanged, full German GeoNames postal-code catalog with 23,296 rows. It is kept
here as a reserve for a possible future city-and-postal-code resolver. Because it is outside
`app/src/main/assets/`, neither this file nor `readme.txt` is packaged in the app.

The app currently packages only `app/src/main/assets/geonames/postal-codes.tsv`. It contains 10,815
five-digit postal codes and one coordinate per code. Each coordinate is the arithmetic mean of all
latitude/longitude pairs for that postal code in `DE.txt`, rounded to five decimal places. This is an
approximation for local result sorting, not a surveyed postal-code boundary centroid.

Regenerate the packaged catalog from the repository root with:

```bash
python3 docs/geonames/average_postal_codes.py
```

Source: GeoNames, https://www.geonames.org/ and
https://download.geonames.org/export/zip/DE.zip. The data is licensed under Creative Commons
Attribution 4.0, https://creativecommons.org/licenses/by/4.0/. The original format and license notes
are preserved in `readme.txt`; attribution is also in the repository `NOTICE` and `README.md`.
The entered postal code is resolved exclusively on the device and is never added to a network request.
