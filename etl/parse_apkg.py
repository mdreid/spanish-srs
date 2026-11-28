#!/usr/bin/env python3
"""Offline ETL pipeline for Spanish Unlock-Gate SRS.

Extracts notes and cards from an Anki .apkg archive (supporting modern
zstd-compressed collection.anki21b as well as legacy collection.anki21 /
collection.anki2), cleans HTML, deduplicates, classifies card_type, computes
initial_rank, and exports a Room-compatible SQLite database (spanish_srs.db).
"""

from __future__ import annotations

import argparse
import html
import os
import re
import shutil
import sqlite3
import subprocess
import sys
import tempfile
import zipfile
from collections import Counter
from dataclasses import dataclass
from pathlib import Path
from typing import Iterable

REPO_ROOT = Path(__file__).resolve().parent.parent
DEFAULT_APKG = REPO_ROOT / "etl" / "raw" / "Spanish.apkg"
DEFAULT_OUTPUT_DB = REPO_ROOT / "etl" / "output" / "spanish_srs.db"
DEFAULT_ANDROID_ASSET_DB = (
    REPO_ROOT
    / "android"
    / "app"
    / "src"
    / "main"
    / "assets"
    / "databases"
    / "spanish_srs.db"
)

LEADING_ARTICLE_RE = re.compile(
    r"^(?:el|la|los|las)\s+", flags=re.IGNORECASE
)
HTML_BR_RE = re.compile(r"<br\s*/?>", flags=re.IGNORECASE)
HTML_TAG_RE = re.compile(r"<[^>]+>")
WHITESPACE_RE = re.compile(r"\s+")

SCHEMA_SQL = """
CREATE TABLE IF NOT EXISTS `cards` (
    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    `note_id` INTEGER NOT NULL,
    `direction` TEXT NOT NULL,
    `prompt` TEXT NOT NULL,
    `answer` TEXT NOT NULL,
    `pos_tag` TEXT NOT NULL,
    `card_type` TEXT NOT NULL,
    `initial_rank` INTEGER NOT NULL,
    `state` INTEGER NOT NULL,
    `due_at` INTEGER NOT NULL,
    `stability` REAL NOT NULL,
    `difficulty` REAL NOT NULL,
    `reps` INTEGER NOT NULL,
    `lapses` INTEGER NOT NULL,
    `last_review_at` INTEGER NOT NULL,
    `normalized_key` TEXT NOT NULL DEFAULT ''
);

CREATE INDEX IF NOT EXISTS `index_cards_state_due_at`
    ON `cards` (`state`, `due_at`);

CREATE INDEX IF NOT EXISTS `index_cards_state_initial_rank`
    ON `cards` (`state`, `initial_rank`);

CREATE INDEX IF NOT EXISTS `index_cards_note_id`
    ON `cards` (`note_id`);

CREATE UNIQUE INDEX IF NOT EXISTS `index_cards_normalized_key`
    ON `cards` (`normalized_key`);

CREATE TABLE IF NOT EXISTS `review_logs` (
    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    `card_id` INTEGER NOT NULL,
    `rating` INTEGER NOT NULL,
    `reviewed_at` INTEGER NOT NULL,
    `source` TEXT NOT NULL,
    `elapsed_ms` INTEGER NOT NULL,
    FOREIGN KEY(`card_id`) REFERENCES `cards`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS `index_review_logs_card_id`
    ON `review_logs` (`card_id`);

CREATE INDEX IF NOT EXISTS `index_review_logs_reviewed_at`
    ON `review_logs` (`reviewed_at`);

CREATE TABLE IF NOT EXISTS `daily_articles` (
    `study_date` TEXT NOT NULL,
    `title` TEXT NOT NULL,
    `source_name` TEXT NOT NULL,
    `url` TEXT NOT NULL,
    `summary` TEXT NOT NULL,
    `body_text` TEXT NOT NULL,
    `word_count` INTEGER NOT NULL,
    `fetched_at` INTEGER NOT NULL,
    `read_at` INTEGER NOT NULL,
    PRIMARY KEY(`study_date`)
);
"""


@dataclass(frozen=True)
class RawNote:
    note_id: int
    deck_order: int
    spanish: str
    english: str
    pos_tag: str
    card_ords: tuple[int, ...]


@dataclass(frozen=True)
class ProcessedCard:
    note_id: int
    direction: str  # "es_to_en" | "en_to_es"
    prompt: str
    answer: str
    pos_tag: str
    card_type: str  # "word" | "phrase" | "sentence"
    initial_rank: int


def clean_html(text: str) -> str:
    """Strip HTML tags, unescape entities, and normalize whitespace."""
    text = HTML_BR_RE.sub(" ", text)
    text = HTML_TAG_RE.sub(" ", text)
    text = html.unescape(text)
    return WHITESPACE_RE.sub(" ", text).strip()


def strip_leading_article(spanish_text: str) -> str:
    """Remove leading Spanish definite articles (el/la/los/las) for ranking."""
    return LEADING_ARTICLE_RE.sub("", spanish_text.strip()).strip()


def classify_card_type(spanish_text: str) -> str:
    """Classify card into word (1 token), phrase (2-4 tokens), or sentence (5+)."""
    effective = strip_leading_article(spanish_text)
    tokens = effective.split()
    count = len(tokens)
    if count <= 1:
        return "word"
    if count <= 4:
        return "phrase"
    return "sentence"


def decompress_zstd(data: bytes) -> bytes:
    """Decompress zstd payload using Python 3.14 stdlib, zstandard, or zstd CLI."""
    try:
        from compression import zstd as stdlib_zstd  # type: ignore[import-not-found]

        return stdlib_zstd.decompress(data)
    except ImportError:
        pass

    try:
        import zstandard  # type: ignore[import-not-found]

        return zstandard.ZstdDecompressor().decompress(data)
    except ImportError:
        pass

    proc = subprocess.run(
        ["zstd", "-d", "-c"],
        input=data,
        capture_output=True,
        check=True,
    )
    return proc.stdout


def extract_anki_db_bytes(apkg_path: Path) -> tuple[str, bytes]:
    """Return (member_name, sqlite_bytes) from an .apkg archive."""
    with zipfile.ZipFile(apkg_path, "r") as zf:
        names = set(zf.namelist())
        if "collection.anki21b" in names:
            return "collection.anki21b", decompress_zstd(zf.read("collection.anki21b"))
        if "collection.anki21" in names:
            return "collection.anki21", zf.read("collection.anki21")
        if "collection.anki2" in names:
            return "collection.anki2", zf.read("collection.anki2")
    raise FileNotFoundError(
        f"No Anki collection database found in {apkg_path}"
    )


def load_raw_notes(apkg_path: Path) -> tuple[str, list[RawNote]]:
    """Load cleaned notes and their card template ordinals from the .apkg."""
    source_name, db_bytes = extract_anki_db_bytes(apkg_path)
    with tempfile.TemporaryDirectory() as tmpdir:
        db_path = Path(tmpdir) / "collection.sqlite"
        db_path.write_bytes(db_bytes)
        conn = sqlite3.connect(db_path)
        try:
            cur = conn.cursor()
            card_ords_by_note: dict[int, list[int]] = {}
            for nid, ord_val in cur.execute(
                "SELECT nid, ord FROM cards ORDER BY nid, ord"
            ):
                card_ords_by_note.setdefault(nid, []).append(int(ord_val))

            notes: list[RawNote] = []
            for idx, (nid, tags, flds) in enumerate(
                cur.execute("SELECT id, tags, flds FROM notes ORDER BY id")
            ):
                parts = flds.split("\x1f")
                if len(parts) < 2:
                    continue
                spanish = clean_html(parts[0])
                english = clean_html(parts[1])
                if not spanish or not english:
                    continue
                pos_tag = " ".join(t for t in tags.strip().split() if t)
                ords = tuple(sorted(set(card_ords_by_note.get(nid, [0]))))
                notes.append(
                    RawNote(
                        note_id=int(nid),
                        deck_order=idx,
                        spanish=spanish,
                        english=english,
                        pos_tag=pos_tag,
                        card_ords=ords,
                    )
                )
            return source_name, notes
        finally:
            conn.close()


def deduplicate_and_rank(
    notes: Iterable[RawNote], directions: str = "both"
) -> tuple[list[ProcessedCard], dict[str, int]]:
    """Deduplicate notes and produce ranked ProcessedCard records.

    directions:
      - "both": emit card per original Anki template ord (0=es_to_en, 1=en_to_es)
      - "es_to_en": emit only Spanish -> English
      - "en_to_es": emit only English -> Spanish
    """
    seen_pairs: set[tuple[str, str]] = set()
    seen_spanish: set[str] = set()
    exact_dups = 0
    spanish_dups = 0

    unique_notes: list[RawNote] = []
    for note in notes:
        pair_key = (note.spanish.casefold(), note.english.casefold())
        sp_key = note.spanish.casefold()
        if pair_key in seen_pairs:
            exact_dups += 1
            continue
        seen_pairs.add(pair_key)
        if sp_key in seen_spanish:
            spanish_dups += 1
        seen_spanish.add(sp_key)
        unique_notes.append(note)

    # Sort shortest-first ignoring leading articles (el/la/los/las),
    # with original Anki deck order as deterministic tiebreaker.
    def sort_key(n: RawNote) -> tuple[int, int, int]:
        eff = strip_leading_article(n.spanish)
        return (len(eff.split()), len(eff), n.deck_order)

    ranked_notes = sorted(unique_notes, key=sort_key)

    cards: list[ProcessedCard] = []
    rank = 1
    for note in ranked_notes:
        card_type = classify_card_type(note.spanish)
        if directions == "both":
            ords = note.card_ords
        elif directions == "es_to_en":
            ords = (0,)
        elif directions == "en_to_es":
            ords = (1,)
        else:
            raise ValueError(f"Unsupported directions: {directions}")

        for ord_val in ords:
            if ord_val == 0:
                cards.append(
                    ProcessedCard(
                        note_id=note.note_id,
                        direction="es_to_en",
                        prompt=note.spanish,
                        answer=note.english,
                        pos_tag=note.pos_tag,
                        card_type=card_type,
                        initial_rank=rank,
                    )
                )
            elif ord_val == 1:
                cards.append(
                    ProcessedCard(
                        note_id=note.note_id,
                        direction="en_to_es",
                        prompt=note.english,
                        answer=note.spanish,
                        pos_tag=note.pos_tag,
                        card_type=card_type,
                        initial_rank=rank,
                    )
                )
            else:
                continue
            rank += 1

    stats = {
        "unique_notes": len(unique_notes),
        "exact_duplicate_notes_removed": exact_dups,
        "same_spanish_different_english_notes": spanish_dups,
        "total_cards": len(cards),
    }
    return cards, stats


def write_sqlite_db(cards: list[ProcessedCard], output_path: Path) -> None:
    """Write Room-compatible SQLite database."""
    output_path.parent.mkdir(parents=True, exist_ok=True)
    if output_path.exists():
        output_path.unlink()

    conn = sqlite3.connect(output_path)
    try:
        conn.executescript(SCHEMA_SQL)
        seen_keys: set[str] = set()
        rows_to_insert = []
        for idx, c in enumerate(cards, start=1):
            spanish_text = c.prompt if c.direction == "es_to_en" else c.answer
            base_key = f"{c.direction}:{spanish_text.strip().lower()}"
            key = base_key if base_key not in seen_keys else f"{base_key}#{idx}"
            seen_keys.add(key)
            rows_to_insert.append(
                (
                    c.note_id,
                    c.direction,
                    c.prompt,
                    c.answer,
                    c.pos_tag,
                    c.card_type,
                    c.initial_rank,
                    key,
                )
            )
        conn.executemany(
            """
            INSERT INTO cards (
                note_id, direction, prompt, answer, pos_tag, card_type,
                initial_rank, state, due_at, stability, difficulty,
                reps, lapses, last_review_at, normalized_key
            ) VALUES (?, ?, ?, ?, ?, ?, ?, 0, 0, 0.0, 0.0, 0, 0, 0, ?)
            """,
            rows_to_insert,
        )
        conn.execute("PRAGMA user_version = 3")
        conn.commit()
    finally:
        conn.close()


def print_inspection_report(
    source_name: str,
    notes: list[RawNote],
    cards: list[ProcessedCard],
    stats: dict[str, int],
) -> None:
    """Print human-readable summary report and sample rows."""
    type_counts = Counter(c.card_type for c in cards)
    dir_counts = Counter(c.direction for c in cards)
    pos_counts = Counter(n.pos_tag or "(none)" for n in notes)

    print("=== Spanish.apkg ETL Inspection Report ===")
    print(f"Source DB member : {source_name}")
    print(f"Unique notes     : {stats['unique_notes']}")
    print(f"Total cards      : {stats['total_cards']}")
    print(f"Directions       : {dict(dir_counts)}")
    print(f"Card types       : {dict(type_counts)}")
    print(f"Exact dup notes  : {stats['exact_duplicate_notes_removed']}")
    print(f"Same-ES notes    : {stats['same_spanish_different_english_notes']}")
    print(f"Top POS tags     : {pos_counts.most_common(8)}")

    print("\n--- 10 Sample Raw Notes (Field 0 = Spanish | Field 1 = English) ---")
    for i, note in enumerate(notes[:10], start=1):
        print(
            f"{i:2d}. [{note.pos_tag or '-':>4}] {note.spanish!r} -> {note.english!r}"
        )

    print("\n--- Top 10 Ranked Cards (initial_rank 1..10) ---")
    for c in cards[:10]:
        print(
            f"#{c.initial_rank:2d} [{c.direction} | {c.card_type:8s} | {c.pos_tag or '-':>4}] "
            f"{c.prompt!r} => {c.answer!r}"
        )


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Parse Spanish.apkg and export Room-compatible spanish_srs.db"
    )
    parser.add_argument(
        "--apkg",
        type=Path,
        default=DEFAULT_APKG,
        help=f"Path to Spanish.apkg (default: {DEFAULT_APKG})",
    )
    parser.add_argument(
        "--output",
        type=Path,
        default=DEFAULT_OUTPUT_DB,
        help=f"Path to output SQLite DB (default: {DEFAULT_OUTPUT_DB})",
    )
    parser.add_argument(
        "--android-asset",
        type=Path,
        default=DEFAULT_ANDROID_ASSET_DB,
        help=f"Path to copy DB into Android assets (default: {DEFAULT_ANDROID_ASSET_DB})",
    )
    parser.add_argument(
        "--directions",
        choices=["both", "es_to_en", "en_to_es"],
        default="both",
        help="Card directions to export (default: both)",
    )
    parser.add_argument(
        "--inspect-only",
        action="store_true",
        help="Run inspection report only without writing spanish_srs.db",
    )
    parser.add_argument(
        "--no-copy-asset",
        action="store_true",
        help="Do not copy the generated DB into Android assets",
    )
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    if not args.apkg.exists():
        print(f"ERROR: .apkg file not found at {args.apkg}", file=sys.stderr)
        return 1

    source_name, notes = load_raw_notes(args.apkg)
    cards, stats = deduplicate_and_rank(notes, directions=args.directions)
    print_inspection_report(source_name, notes, cards, stats)

    if args.inspect_only:
        return 0

    write_sqlite_db(cards, args.output)
    print(f"\nWrote SQLite DB  : {args.output} ({args.output.stat().st_size:,} bytes)")

    if not args.no_copy_asset:
        args.android_asset.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(args.output, args.android_asset)
        print(f"Copied to Android: {args.android_asset}")

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
