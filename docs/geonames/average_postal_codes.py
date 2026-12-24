from collections import defaultdict
from pathlib import Path

SOURCE = Path(__file__).with_name("DE.txt")
TARGET = Path(__file__).resolve().parents[2] / "app/src/main/assets/geonames/postal-codes.tsv"


def main():
    groups = defaultdict(list)
    for line_number, line in enumerate(SOURCE.read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip():
            continue
        fields = line.split("\t")
        if len(fields) < 11:
            raise ValueError(f"Invalid GeoNames row {line_number}")
        postal_code = fields[1].strip()
        if len(postal_code) != 5 or not postal_code.isdigit():
            raise ValueError(f"Invalid postal code on row {line_number}")
        lat = float(fields[9])
        lon = float(fields[10])
        if not (-90 <= lat <= 90 and -180 <= lon <= 180):
            raise ValueError(f"Invalid coordinate on row {line_number}")
        groups[postal_code].append((lat, lon))

    output = "".join(
        f"{postal_code}\t{sum(values[0] for values in coordinates) / len(coordinates):.5f}\t"
        f"{sum(values[1] for values in coordinates) / len(coordinates):.5f}\n"
        for postal_code, coordinates in sorted(groups.items())
    )
    TARGET.parent.mkdir(parents=True, exist_ok=True)
    TARGET.write_text(output, encoding="utf-8")


if __name__ == "__main__":
    main()
