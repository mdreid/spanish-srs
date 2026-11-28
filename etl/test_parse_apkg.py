#!/usr/bin/env python3
"""Unit tests for the Spanish.apkg ETL pipeline."""

from __future__ import annotations

import sqlite3
import tempfile
import unittest
from pathlib import Path

from etl.parse_apkg import (
    DEFAULT_APKG,
    RawNote,
    classify_card_type,
    clean_html,
    deduplicate_and_rank,
    load_raw_notes,
    strip_leading_article,
    write_sqlite_db,
)


class TestParseApkg(unittest.TestCase):
    def test_clean_html(self) -> None:
        raw = "<div><b>el&nbsp;esfuerzo</b><br/>  extra</div>"
        self.assertEqual(clean_html(raw), "el esfuerzo extra")

    def test_strip_leading_article(self) -> None:
        self.assertEqual(strip_leading_article("el siglo"), "siglo")
        self.assertEqual(strip_leading_article("La madrugada"), "madrugada")
        self.assertEqual(strip_leading_article("los parientes"), "parientes")
        self.assertEqual(strip_leading_article("las casas"), "casas")
        self.assertEqual(strip_leading_article("juvenil"), "juvenil")

    def test_classify_card_type(self) -> None:
        self.assertEqual(classify_card_type("el siglo"), "word")
        self.assertEqual(classify_card_type("juvenil"), "word")
        self.assertEqual(classify_card_type("de mediana edad"), "phrase")
        self.assertEqual(
            classify_card_type("no tengo ni idea de qué pasó"), "sentence"
        )

    def test_deduplicate_and_rank(self) -> None:
        notes = [
            RawNote(1, 0, "de mediana edad", "middle-aged", "adj", (0, 1)),
            RawNote(2, 1, "el siglo", "the century", "noun", (0, 1)),
            RawNote(3, 2, "el siglo", "the century", "noun", (0, 1)),  # exact dup
            RawNote(4, 3, "sol", "sun", "noun", (0,)),
        ]
        cards, stats = deduplicate_and_rank(notes, directions="both")
        self.assertEqual(stats["unique_notes"], 3)
        self.assertEqual(stats["exact_duplicate_notes_removed"], 1)
        self.assertEqual(stats["total_cards"], 5)
        # "sol" (len 3) < "siglo" (len 5) < "de mediana edad" (3 tokens)
        self.assertEqual(cards[0].prompt, "sol")
        self.assertEqual(cards[0].initial_rank, 1)
        self.assertEqual(cards[1].prompt, "el siglo")
        self.assertEqual(cards[1].direction, "es_to_en")
        self.assertEqual(cards[2].prompt, "the century")
        self.assertEqual(cards[2].direction, "en_to_es")

    def test_full_apkg_build_and_schema(self) -> None:
        self.assertTrue(DEFAULT_APKG.exists(), f"Missing {DEFAULT_APKG}")
        source_name, notes = load_raw_notes(DEFAULT_APKG)
        self.assertEqual(source_name, "collection.anki21b")
        self.assertEqual(len(notes), 6035)

        cards, stats = deduplicate_and_rank(notes, directions="both")
        self.assertEqual(stats["total_cards"], 12069)

        with tempfile.TemporaryDirectory() as tmpdir:
            db_path = Path(tmpdir) / "spanish_srs.db"
            write_sqlite_db(cards, db_path)

            conn = sqlite3.connect(db_path)
            try:
                cur = conn.cursor()
                count = cur.execute("SELECT COUNT(*) FROM cards").fetchone()[0]
                self.assertEqual(count, 12069)

                empties = cur.execute(
                    "SELECT COUNT(*) FROM cards WHERE prompt = '' OR answer = ''"
                ).fetchone()[0]
                self.assertEqual(empties, 0)

                user_ver = cur.execute("PRAGMA user_version").fetchone()[0]
                self.assertEqual(user_ver, 3)

                tables = {
                    r[0]
                    for r in cur.execute(
                        "SELECT name FROM sqlite_master WHERE type='table'"
                    )
                }
                self.assertIn("cards", tables)
                self.assertIn("review_logs", tables)
            finally:
                conn.close()


if __name__ == "__main__":
    unittest.main()
