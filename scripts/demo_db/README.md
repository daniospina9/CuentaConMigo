# Demo database generator

Builds a fake, coherent `demo.db` (Room schema v18, user "Demo", Sep 1 - Dec 6 2026)
for README screenshots/GIFs. The schema is read from
`app/schemas/com.example.cuentaconmigo.core.db.AppDatabase/18.json`, and rows mirror
what the app's use cases write (stdlib Python only, fixed random seed).

```
python scripts/demo_db/generate_demo_db.py --out demo.db
```

It prints integrity, foreign key, schema and balance checks after writing.

Restore on a device: copy the file to the phone (`adb push demo.db /sdcard/Download/demo.db`),
then in the app go to Settings -> import/restore backup and pick `demo.db`. The app
restarts; select the "Demo" user.
