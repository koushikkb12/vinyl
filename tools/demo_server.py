"""Loopback-only Navidrome contract fixture. Use http://10.0.2.2:14533/music in the emulator."""
import argparse
import hashlib
import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse

ROOT = Path(__file__).resolve().parents[1] / "app/src/main/res"
AUDIO = ROOT / "raw/slow.flac"
SONG = dict(id="fixture", title="Slow Motion", artist="Mira Vale", album="Light Leaks",
            albumId="demoalbum", artistId="artist", duration=48, track=1, genre="Pop",
            suffix="flac", samplingRate=44100, bitDepth=16, size=AUDIO.stat().st_size, coverArt="sleeve")
ART = ("drift", "sun", "blue", "green", "red")


def fixture_song(index):
    if index == 0:
        return SONG
    album, track = divmod(index - 1, 10)
    return dict(SONG, id=f"test{index}", albumId=f"record{album}",
                album=f"Session {album+1:04d}", artist=f"Studio {album%50+1:02d}",
                artistId=f"artist{album%50}", title=f"Take {track+1:02d}",
                track=track+1, coverArt=ART[(album+1) % len(ART)])


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_GET(self):
        u = urlparse(self.path)
        args = {k: v[0] for k, v in parse_qs(u.query).items()}
        method = u.path.split("/")[-1]
        print(method, flush=True)
        if not u.path.startswith("/music/rest/"):
            return self.send_error(404)
        salt = args.get("s", "")
        result = dict(status="ok", type="navidrome", version="1.16.1")
        if not (args.get("apiKey") == "demo" or
                (args.get("u") == "demo" and args.get("t") == hashlib.md5(("demo"+salt).encode()).hexdigest())):
            result.update(status="failed", error=dict(code=40, message="Unauthorized"))
        elif method == "search3":
            offset = max(0, int(args.get("songOffset", 0)))
            limit = max(0, min(500, int(args.get("songCount", 20))))
            end = min(self.server.songs, offset + limit)
            result["searchResult3"] = dict(song=[fixture_song(i) for i in range(offset, end)])
        elif method == "getPlaylists":
            result["playlists"] = dict(playlist=[dict(name="Local test", id="list", songCount=1, coverArt="sleeve")])
        elif method == "getPlaylist":
            result["playlist"] = dict(entry=[SONG])
        elif method == "getLyricsBySongId":
            result["lyricsList"] = dict(structuredLyrics=[dict(synced=True, lang="en", line=[
                dict(start=i*4000, value=line) for i, line in enumerate(
                    ["Local test recording", "We move in slow motion", "Like light across the water", "音楽", "Instrumental"])])])
        elif method == "stream":
            if args.get("format") != "raw":
                return self.send_error(400)
            return self.media(AUDIO, "audio/flac")
        elif method == "getCoverArt":
            cover = args.get("id")
            name = cover if cover in ART else "drift"
            return self.media(ROOT / f"drawable-nodpi/{name}.png", "image/png")
        elif method not in ("ping","star","unstar"):
            return self.send_error(404)
        data = json.dumps({"subsonic-response": result}).encode()
        self.send_response(200)
        self.send_header("Content-Type","application/json")
        self.send_header("Content-Length",str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def media(self, path, mime):
        data = path.read_bytes()
        start = int(self.headers.get("Range","bytes=0-").split("=")[1].split("-")[0])
        self.send_response(206 if start else 200)
        self.send_header("Content-Type",mime)
        self.send_header("Accept-Ranges","bytes")
        if start:
            self.send_header("Content-Range",f"bytes {start}-{len(data)-1}/{len(data)}")
        self.send_header("Content-Length",str(len(data)-start))
        self.end_headers()
        self.wfile.write(data[start:])


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--songs", type=int, default=1, help="Synthetic catalogue size")
    with ThreadingHTTPServer(("127.0.0.1",14533),Handler) as server:
        server.songs = max(0, parser.parse_args().songs)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass
