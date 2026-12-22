# Google Play store listing

What the Play Console listing of `io.solidping.app` shows, kept here so it changes by review.

- `listing/<locale>.txt`: title (30 characters at most), short description (80) and full description (4000), above and
  below the `---` line. en-US is the default language.
- `graphics/`: the store icon and the banner. `screenshots/`: from the API 35 end-to-end job of CI (artifact `e2e-api35`).
- `scripts/store-publish.py` sends all of it to Google Play. It reads the service account from `PLAY_SERVICE_ACCOUNT_JSON`.
- Privacy policy: https://www.solidping.io/legal/mobile-app (solidping-website repository).
