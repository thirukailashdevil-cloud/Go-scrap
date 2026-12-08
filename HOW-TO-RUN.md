# How to run this project

This archive holds your website's code, its database and uploaded files (in
`apps/pocketbase/pb_data/`, if it uses PocketBase) and its secrets (in `.env`).

`.env` holds every secret of the site, including the keys to its database admin
account. Keep it private, and never commit it to a public repository.

## 1. Install the tools

- Node.js 22 or later: https://nodejs.org/
- Bun, which installs the dependencies the way the platform does, from `bun.lock`: https://bun.sh/
- PocketBase 0.40.4, if the project has an `apps/pocketbase` folder: download the build for your system from https://github.com/pocketbase/pocketbase/releases/tag/v0.40.4. Unzip it and put the `pocketbase` program on your `PATH`.

## 2. Install the dependencies

In the project folder, run:

```sh
bun install
```

## 3. Point the site at your computer

On the published site, addresses starting with `/hcgi/api` reach its API server and
`/hcgi/platform` reaches PocketBase. Nothing answers them on your computer, so search
the project for them (usually in `apps/web/src/lib/`) and replace:

- `/hcgi/api` with `http://localhost:3001`
- `/hcgi/platform` with `http://localhost:8090`

Leave full addresses built from `WEBSITE_DOMAIN`, such as
`https://${process.env.WEBSITE_DOMAIN}/hcgi/platform`: they point at the published site.

If the project has an `apps/api` folder, also set `CORS_ORIGIN` in `.env` to
`http://localhost:3000`, so the API server accepts requests from the site.

## 4. Start the site

```sh
npx dotenv-cli --no-expand -e .env -- npm run dev
```

On macOS or Linux you can load `.env` with your shell instead:

```sh
set -a; . ./.env; set +a
npm run dev
```

Then open http://localhost:3000.
