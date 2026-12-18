# Deploying

The app is a standard Spring Boot jar in a Docker image (see `Dockerfile`).
It keeps no database. Event sign-ups (`signups.json`), deck reservations
(`deck-reservations.json`) and the last deck list fetched from Moxfield
(`moxfield-decks.json`) are saved as JSON files in the data folder:
`./data` by default, `/app/data` in the Docker image, or wherever
`LIGA_DATA_DIR` points.
They survive restarts and redeploys as long as that folder is on
persistent storage; in Docker, mount a volume at `/app/data` (the image
declares it as a `VOLUME`). Without persistent storage, every redeploy
starts them empty again. Only the cart lives in memory, tied to the
visitor's browser session, so it isn't saved anywhere.

## Required environment variables

Set these on whichever host you deploy to — they're never baked into the
image. See `.env.example` for the same list with explanations.

| Variable              | Required | Notes                                                             |
|------------------------|----------|--------------------------------------------------------------------|
| `GOOGLE_CALENDAR_ID`   | yes      | Public Google Calendar ID                                         |
| `GOOGLE_API_KEY`       | yes      | Google API key with Calendar API enabled                          |
| `LIGA_WHATSAPP_NUMBER` | yes      | WhatsApp number orders/reservations are sent to, digits only       |
| `MOXFIELD_SYNC_TOKEN`  | no*      | Shared secret for `POST /internal/moxfield-decks-sync` — see "Keeping the deck list live" below |
| `PORT` or `SERVER_PORT`| no       | Which port the container listens on; most hosts set `PORT` for you |
| `GOOGLE_CLIENT_ID`     | no       | OAuth client ID for "Entrar con Google"; leave unset to turn sign-in off — see "Sign-in with Google" below |
| `GOOGLE_CLIENT_SECRET` | no       | That OAuth client's secret |
| `LIGA_ADMIN_EMAILS`    | no       | Comma-separated emails that are always Administrador when they sign in with Google — see "Roles" below |
| `LIGA_CONTACT_EMAIL`   | no       | Contact email shown on `/privacidad` and `/condiciones` next to the WhatsApp link |
| `LIGA_DATA_DIR`        | no       | Folder for the JSON data files (default `./data`, i.e. `/app/data` in the image); must be on persistent storage |

\* Required in practice on hosts Cloudflare blocks by IP (confirmed for Render) — otherwise `/mazos` and the deck reservation flow get stuck on the bundled snapshot in `DeckCatalog`, which can show a deck that's since been made private on Moxfield.

## Sign-in with Google

Visitors can sign in with their Google account ("Entrar" in the header).
It's optional: every page stays public. Google handles the password; the
site only receives the name, email and picture. To turn it on:

1. In [Google Cloud Console](https://console.cloud.google.com/) (the same
   project as the Calendar API key works), open "APIs & Services" ->
   "OAuth consent screen" and set it up as "External", with the league's
   name and a support email. While it's in "Testing" mode only the Google
   accounts listed under "Test users" can sign in; "Publish app" opens it
   to everyone (only the basic name/email/picture scopes are used, so no
   Google review is needed).
2. "APIs & Services" -> "Credentials" -> "Create credentials" ->
   "OAuth client ID", type "Web application". Under "Authorized redirect
   URIs" add `https://<your-host>/login/oauth2/code/google`, plus
   `http://localhost:8080/login/oauth2/code/google` to try it locally.
3. Set the client ID and secret it shows as `GOOGLE_CLIENT_ID` and
   `GOOGLE_CLIENT_SECRET` on the host (and in `.env` locally), then restart.
4. To publish, the consent screen's "Branding" page needs the app's links:
   home page `https://<your-host>/`, privacy policy
   `https://<your-host>/privacidad`, terms of service
   `https://<your-host>/condiciones`, and `<your-host>` under "Authorized
   domains". Both pages are linked from every page's footer
   (`LegalController`); update their text if the site starts storing
   other personal data.

Without `GOOGLE_CLIENT_ID` the "Entrar" button simply doesn't appear.
Once signed in, visitors stay signed in for 30 days from their last visit,
even across restarts and redeploys: a signed `lpm_recordar` cookie brings
them back (see `GoogleRememberMeServices`). It's signed with a key derived
from `GOOGLE_CLIENT_SECRET`, so changing that secret signs everyone out.
The app trusts the proxy's `X-Forwarded-Proto` (`server.forward-headers-strategy=native`)
so it knows the site is on https: cookies get marked Secure and the
redirect URI sent to Google starts with `https://`.

## Roles

Everyone who signs in with Google is recorded in `users.json` (in
`LIGA_DATA_DIR`, next to the sign-ups) and starts as **Jugador**:

| Role          | Can                                                                 |
|---------------|---------------------------------------------------------------------|
| Jugador       | Sign up, reserve decks, see and cancel their own sign-ups (`/mis-inscripciones`) |
| Organizador   | Also the organizers' panel (`/organizacion`): every upcoming sign-up and deck reservation, and cancelling anyone's |
| Administrador | Also assigning roles (`/admin/usuarios`)                            |

Set `LIGA_ADMIN_EMAILS` to your own Google email (several, comma-separated,
if you like). Those accounts are always Administrador and their role can't
be changed from the site, so the league can't lock itself out. Sign in once,
then give other people their role from **Usuarios y roles** in the account
menu; a change applies from that person's next page.

## Maintenance page during deploys

Because the site keeps its data on a disk, Render stops the running app
before it starts the new one, so for a few seconds per deploy the site is
down. `.github/workflows/deploy.yml` deploys `main` itself and covers that
gap with Render's maintenance mode: while the app restarts, visitors get
the "Estamos actualizando el sitio" page (`maintenance/public/index.html`),
which reloads itself every 15 seconds until the site is back. The build
runs with the old version still serving; maintenance mode is on only from
the swap until the new version is live, and is always turned off again,
even if the deploy fails.

Maintenance mode needs a paid Render web service (which a disk already
requires). One-time setup:

1. **Publish the page.** In Render: New -> Static Site, same repository,
   branch `main`, build command empty, publish directory
   `maintenance/public`. The free plan is enough. Note its URL (e.g.
   `https://lpm-mantenimiento.onrender.com`). It has to be a different
   service: Render can't show a page of the service that's in maintenance.
2. **Create an API key.** Render -> Account Settings -> API Keys -> Create.
3. **Add them to GitHub** (repository Settings -> Secrets and variables ->
   Actions):
   - Secret `RENDER_API_KEY`: the key from step 2.
   - Secret `RENDER_SERVICE_ID`: the web service's id, the `srv-...` part of
     its dashboard URL.
   - Variable (Variables tab) `MAINTENANCE_PAGE_URL`: the URL from step 1.
4. **Turn off Render's own auto-deploy** on the web service: Settings ->
   Auto-Deploy -> Off. Otherwise every push deploys twice. Do this last:
   until `RENDER_API_KEY` is set the workflow skips itself.
5. **Try it**: GitHub -> Actions -> Deploy to Render -> Run workflow, and
   open the site while the log says "Maintenance page on".

If a run ever leaves the page up (the last step says so), turn it off in
Render: web service -> Settings -> Maintenance Mode.

To change the page, edit `maintenance/page.template.html` and run
`python maintenance/build.py` (needs Pillow); it embeds the logos and the
title font, since the page can't load files from the site while it's in
maintenance.

## Keeping the deck list live (Moxfield + Cloudflare)

`MoxfieldDeckService` fetches the league's decks straight from Moxfield on
every request, so a deck set private there stops showing up here too. On
most networks that works out of the box (it shells out to `curl`, since
Moxfield's API blocks every plain Java HTTP client's TLS fingerprint — see
that class's Javadoc). On some hosts it still fails, because Cloudflare
separately blocks known hosting-provider IP ranges regardless of client —
confirmed on Render, where `curl` itself gets rejected with exit code 22.

If that's the case for your host too (check its logs for "Moxfield fetch
failed" / "curl exited with"), set it up to receive scheduled pushes
instead of fetching directly:

1. Deploy with `MOXFIELD_SYNC_TOKEN` set to a random secret (e.g.
   `openssl rand -hex 32`).
2. In the GitHub repo, add two Actions secrets (Settings → Secrets and
   variables → Actions): `MOXFIELD_SYNC_URL` set to
   `https://<your-host>/internal/moxfield-decks-sync`, and
   `MOXFIELD_SYNC_TOKEN` set to the same value as step 1.
3. `.github/workflows/sync-moxfield-decks.yml` then pushes a fresh deck
   list from GitHub's own runners every 15 minutes.

GitHub auto-disables a scheduled workflow after 60 days with no repo
activity (easy to hit in the off-season) — a push, or "Enable workflow" on
the Actions tab, turns it back on.

## Building and testing the image locally

```bash
docker build -t lpm-app .
docker run --rm -p 8080:8080 \
  -e GOOGLE_CALENDAR_ID=your-calendar-id@group.calendar.google.com \
  -e GOOGLE_API_KEY=your-api-key \
  -e LIGA_WHATSAPP_NUMBER=59800000000 \
  lpm-app
```

Then open http://localhost:8080.

## Free hosting options that run a Dockerfile as-is

**Render** (recommended starting point) — connect the GitHub repo, pick
"Web Service" → "Docker" (it finds the `Dockerfile` automatically), add the
environment variables above in its dashboard, deploy. Free web services
sleep after ~15 minutes idle and take a short while to wake up on the next
request — fine for a low-traffic league site.

Other Docker-friendly free tiers, if Render doesn't suit:
- **Fly.io** — generous free allowance, needs a card on file even for the
  free tier, a bit more CLI-driven (`fly launch`/`fly deploy`).
- **Google Cloud Run** — pay-per-use with a large free monthly quota,
  scales to zero, needs a Google Cloud billing account set up (free tier
  covers a hobby site's usage).
- **Koyeb** — has a small always-on free instance, similar dashboard-driven
  flow to Render.

Free-tier terms change often — check current limits before committing to
one.
