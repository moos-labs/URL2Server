# URL2Server

Lightweight Android app: give it a URL, it downloads the file **directly to your
server** — streaming, without storing the whole file on the phone — and resumes
after interruption.

- Protocols: FTP, SMB (including SMB1), SFTP, WebDAV
- Per-operation resume detection; if the server cannot resume, falls back to
  download-to-phone first, then upload (checks free space, deletes local copy)
- Unlimited parallel transfers, queue ("After Active"), prioritize / pause / cancel by swipe
- Share-sheet target: share a link to URL2Server, pick a server, done
- Live progress notifications, auto-resume after app death or phone restart
- Passwords encrypted with Android Keystore; no trackers, no analytics

## Install / updates (Obtainium)

Add this repo in [Obtainium](https://github.com/ImranR98/Obtainium):
`https://github.com/moos-labs/URL2Server` — every push to `main` builds a signed
APK and publishes it as a GitHub Release (version `yyyy.mm.dd-hh.mm`, Cairo time).

## License

MIT
