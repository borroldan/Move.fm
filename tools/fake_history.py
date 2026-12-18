"""Makes a made-up Spotify listening history for testing the statistics page.

The output has the form of Spotify's extended streaming history download
(Streaming_History_Audio_*.json), so the app's own import reads it, and
"Remove imported listens" removes it again in one step.

The listener starts in a rock comfort zone and slowly explores other genres,
so the comfort zone, variety and "since you started" views have something to
show. Songs are real, well-known tracks so the genre lookup finds them; the
listening itself is invented. Mark screenshots made with it as test data.

The import only takes listens before the first one the app synced from
Spotify, so pass that day as --until.

    python tools/fake_history.py --until 2026-11-20 --weeks 30
"""

import argparse
import json
import random
from datetime import date, datetime, timedelta, timezone

# (artist, title, album, length in seconds)
CATALOG = {
    "rock": [
        ("Nirvana", "Smells Like Teen Spirit", "Nevermind", 301),
        ("Nirvana", "Come as You Are", "Nevermind", 219),
        ("Foo Fighters", "Everlong", "The Colour and the Shape", 250),
        ("Pearl Jam", "Alive", "Ten", 341),
        ("Red Hot Chili Peppers", "Californication", "Californication", 321),
        ("Red Hot Chili Peppers", "Scar Tissue", "Californication", 215),
        ("The Cranberries", "Zombie", "No Need to Argue", 306),
        ("Radiohead", "Karma Police", "OK Computer", 264),
        ("Radiohead", "Creep", "Pablo Honey", 238),
        ("Arctic Monkeys", "Do I Wanna Know?", "AM", 272),
        ("The Killers", "Mr. Brightside", "Hot Fuss", 222),
        ("Queen", "Bohemian Rhapsody", "A Night at the Opera", 355),
        ("Led Zeppelin", "Stairway to Heaven", "Led Zeppelin IV", 482),
        ("The White Stripes", "Seven Nation Army", "Elephant", 232),
    ],
    "pop": [
        ("Michael Jackson", "Billie Jean", "Thriller", 294),
        ("Madonna", "Like a Prayer", "Like a Prayer", 339),
        ("Dua Lipa", "Levitating", "Future Nostalgia", 203),
        ("The Weeknd", "Blinding Lights", "After Hours", 200),
        ("ABBA", "Dancing Queen", "Arrival", 231),
    ],
    "electronic": [
        ("Daft Punk", "Around the World", "Homework", 429),
        ("Daft Punk", "One More Time", "Discovery", 320),
        ("Massive Attack", "Teardrop", "Mezzanine", 331),
        ("Moby", "Porcelain", "Play", 241),
    ],
    "jazz": [
        ("Miles Davis", "So What", "Kind of Blue", 562),
        ("Dave Brubeck Quartet", "Take Five", "Time Out", 324),
        ("John Coltrane", "Naima", "Giant Steps", 261),
        ("Herbie Hancock", "Cantaloupe Island", "Empyrean Isles", 332),
    ],
    "hip hop": [
        ("Kendrick Lamar", "HUMBLE.", "DAMN.", 177),
        ("Outkast", "Ms. Jackson", "Stankonia", 270),
        ("A Tribe Called Quest", "Can I Kick It?", "People's Instinctive Travels and the Paths of Rhythm", 251),
        ("Nas", "N.Y. State of Mind", "Illmatic", 294),
    ],
    "soul": [
        ("Marvin Gaye", "What's Going On", "What's Going On", 233),
        ("Aretha Franklin", "Respect", "I Never Loved a Man the Way I Love You", 147),
        ("Stevie Wonder", "Superstition", "Talking Book", 266),
    ],
    "classical": [
        ("Ludwig van Beethoven", "Symphony No. 5 in C Minor, Op. 67: I. Allegro con brio", "Beethoven: Symphonies Nos. 5 & 7", 450),
        ("Claude Debussy", "Clair de lune", "Debussy: Suite bergamasque", 300),
        ("Erik Satie", "Gymnopédie No. 1", "Satie: Gymnopédies", 200),
    ],
    "latin": [
        ("Buena Vista Social Club", "Chan Chan", "Buena Vista Social Club", 256),
        ("Antônio Carlos Jobim", "Águas de Março", "Elis & Tom", 213),
    ],
    "metal": [
        ("Metallica", "Enter Sandman", "Metallica", 331),
        ("Black Sabbath", "Paranoid", "Paranoid", 168),
        ("Iron Maiden", "The Trooper", "Piece of Mind", 250),
    ],
    "folk": [
        ("Bob Dylan", "Blowin' in the Wind", "The Freewheelin' Bob Dylan", 168),
        ("Simon & Garfunkel", "The Sound of Silence", "Sounds of Silence", 185),
        ("Fleet Foxes", "White Winter Hymnal", "Fleet Foxes", 147),
    ],
}

# Genres the listener moves into one after another, after this share of the time has passed.
EXPLORATION = [("electronic", 0.15), ("soul", 0.3), ("jazz", 0.45), ("hip hop", 0.55), ("folk", 0.65), ("classical", 0.75), ("latin", 0.85)]


def genre_weights(progress: float) -> dict:
    """How likely each genre is at this point of the history (0 = start, 1 = end)."""
    weights = {"rock": 8.0, "pop": 1.5, "metal": 0.4}
    for genre, starts in EXPLORATION:
        if progress >= starts:
            # Grows for a while after it is found, then settles.
            weights[genre] = min(2.5, 0.5 + (progress - starts) * 12)
    # The comfort zone slowly loses ground.
    weights["rock"] = 8.0 - 4.0 * progress
    return weights


def listen_length(length_s: int, rng: random.Random) -> int:
    """Milliseconds played: mostly whole, sometimes skipped early or halfway."""
    roll = rng.random()
    if roll < 0.12:
        return rng.randint(5, 29) * 1000  # skipped at once; the import ignores these
    if roll < 0.30:
        return int(length_s * rng.uniform(0.2, 0.8) * 1000)
    return length_s * 1000


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--until", required=True, help="first day NOT to fill (the day of your first synced listen), YYYY-MM-DD")
    parser.add_argument("--weeks", type=int, default=30, help="how many weeks before --until to fill (default 30)")
    parser.add_argument("--seed", type=int, default=7, help="random seed, for the same history every time")
    parser.add_argument("--out", default="Streaming_History_Audio_test_data.json", help="output file name")
    args = parser.parse_args()

    rng = random.Random(args.seed)
    until = date.fromisoformat(args.until)
    start = until - timedelta(weeks=args.weeks)
    days = (until - start).days
    entries = []
    for offset in range(days):
        day = start + timedelta(days=offset)
        progress = offset / max(days - 1, 1)
        # Some days off; weekends a little busier.
        if rng.random() < 0.15:
            continue
        count = rng.randint(4, 14) + (4 if day.weekday() >= 5 else 0)
        weights = genre_weights(progress)
        genres, odds = zip(*weights.items())
        # Listening in one or two sessions, songs one after another.
        sessions = [rng.randint(7, 21) for _ in range(1 if count < 8 else 2)]
        per_session = [count // len(sessions)] * len(sessions)
        for hour, n in zip(sessions, per_session):
            clock = datetime(day.year, day.month, day.day, hour, rng.randint(0, 59), tzinfo=timezone.utc)
            for _ in range(n):
                genre = rng.choices(genres, odds)[0]
                artist, title, album, length = rng.choice(CATALOG[genre])
                played = listen_length(length, rng)
                clock += timedelta(milliseconds=played)
                if clock.date() >= until:
                    break
                entries.append({
                    # Like Spotify's download: the time the listen ended.
                    "ts": clock.strftime("%Y-%m-%dT%H:%M:%SZ"),
                    "ms_played": played,
                    "master_metadata_track_name": title,
                    "master_metadata_album_artist_name": artist,
                    "master_metadata_album_album_name": album,
                    "spotify_track_uri": None,
                })
                clock += timedelta(seconds=rng.randint(0, 5))
    with open(args.out, "w", encoding="utf-8") as f:
        json.dump(entries, f, ensure_ascii=False, indent=1)
    print(f"{len(entries)} made-up listens from {start} to {until - timedelta(days=1)} written to {args.out}")


if __name__ == "__main__":
    main()
