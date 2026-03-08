# rsser

A Dockerised Java web application that serves RSS podcast feeds from folders of audio files. Each subfolder beneath a configurable root directory becomes its own feed, with files rotated in and out on a schedule.

## How it works

- Each folder under the root contains audio files and a `schedule.json` metadata file.
- The `schedule.json` defines the feed metadata and a rotation schedule.
- A cron expression controls when each successive file is rotated into the feed, starting from `start_date`.
- The feed shows at most **10 items** at any time (a sliding window of the most recently rotated-in files).
- Rotation is **circular** — after the last file is rotated in, it wraps back to the first.
- Audio metadata (title, artist, album, duration) is read from file tags automatically.
- Feeds are served as RSS 2.0 with iTunes podcast extensions, compatible with podcast apps.

## Quick start

### With Docker Compose

```bash
docker compose up --build
```

This builds the app, mounts `./example-feeds` as the feed root, and serves on port 8080.

### Without Docker

Requires Java 17+.

```bash
RSSER_ROOT_FOLDER=./example-feeds mvn spring-boot:run
```

### Verify

- Browse feeds: http://localhost:8080/
- Fetch a feed: http://localhost:8080/feed/my-podcast

## Folder structure

```
<root-folder>/
  my-podcast/
    schedule.json
    episode01.mp3
    episode02.mp3
    episode03.mp3
  another-feed/
    schedule.json
    track1.m4a
    track2.m4a
```

Each subfolder with a `schedule.json` is exposed as a feed at `/feed/<folder-name>`.

## schedule.json

```json
{
  "title": "My Podcast",
  "description": "An example audio feed",
  "author": "Podcast Author",
  "language": "en",
  "image_url": "https://example.com/cover.jpg",
  "start_date": "2026-03-01T00:00:00Z",
  "cron": "0 0 8 * * *",
  "file_order": [
    "episode01.mp3",
    "episode02.mp3",
    "episode03.mp3"
  ]
}
```

| Field | Required | Description |
|---|---|---|
| `title` | No | Feed title. Defaults to the folder name. |
| `description` | No | Feed description. |
| `author` | No | Feed/episode author (iTunes). |
| `language` | No | Language code (e.g. `en`). |
| `image_url` | No | Podcast cover image URL (iTunes). |
| `start_date` | **Yes** | ISO 8601 timestamp for when rotation begins. No files appear before this date. |
| `cron` | **Yes** | Spring cron expression (6 fields: second minute hour day-of-month month day-of-week). Each trigger rotates in the next file. |
| `file_order` | No | Explicit ordering of audio files. If omitted, files are sorted alphabetically. |

### Cron examples

| Expression | Meaning |
|---|---|
| `0 0 8 * * *` | Every day at 08:00 |
| `0 0 */2 * * *` | Every 2 hours |
| `0 0 9 * * MON` | Every Monday at 09:00 |
| `0 0 0 1,15 * *` | 1st and 15th of each month at midnight |
| `0 30 6 * * MON-FRI` | Weekdays at 06:30 |

Note: Spring cron uses 6 fields (including seconds) and does not support `@daily`-style shortcuts.

## Rotation example

Given 5 files (`a.mp3` through `e.mp3`), `start_date` of March 1st, and `cron` of `"0 0 8 * * *"` (daily at 08:00):

| Date | Feed contents (newest first) |
|---|---|
| Mar 1 | a |
| Mar 2 | b, a |
| Mar 3 | c, b, a |
| Mar 5 | e, d, c, b, a |
| Mar 10 | e, d, c, b, a, **e**, **d**, **c**, **b**, **a** |
| Mar 11 | **a**, e, d, c, b, a, e, d, c, b |

After 10 items the oldest rolls off. After file `e`, it wraps back to `a`.

## API endpoints

| Method | Path | Description |
|---|---|---|
| `GET` | `/` | HTML listing of all available feeds |
| `GET` | `/feed/{name}` | RSS 2.0 XML feed with iTunes extensions |
| `GET` | `/audio/{feed}/{file}` | Stream an audio file |

## Configuration

All settings are configurable via environment variables:

| Variable | Default | Description |
|---|---|---|
| `RSSER_ROOT_FOLDER` | `/feeds` | Root directory containing feed subfolders |
| `RSSER_BASE_URL` | `http://localhost:8080` | Base URL used in feed links and enclosures |
| `RSSER_PORT` | `8080` | Server port |

## Supported audio formats

MP3, M4A, M4B, OGG, FLAC, WAV, WMA.

Metadata (title, artist, album, duration) is extracted from tags where available. Files without readable tags use the filename (minus extension) as the title.

## Building

```bash
# Run tests
mvn test

# Package
mvn package

# Docker image only
docker build -t rsser .
```

## Tech stack

- Java 17 / Spring Boot 3.4
- ROME + ROME Modules (RSS generation with iTunes extensions)
- JAudioTagger (audio metadata extraction)
- Lombok
- Multi-stage Docker build (Eclipse Temurin JDK 21)
