# Tamqor

Tamqor is an operations and profit app for small Indian e-commerce sellers. Upload your marketplace reports once and it shows
what you really earn on every listing and product, after fees, returns, ads, GST and your buying cost. It can also pack,
label and dispatch Flipkart orders for you. Live at https://tamqor.com. Contact: connect@tamqor.com.

This repository holds the web app (React), the server (Spring Boot, Postgres) and the deployment files.

## Features available today

### Reading your business (web app, after login)

| Menu | What you get |
|---|---|
| **Command Center** | A board-style summary of the month: headline, key figures with change against last month and a small trend for each, a month-by-month table, a financial-year view with a sales / profit / ad-spend trend chart and year-to-date totals, and an action list grouped by what needs you. New sellers also see a setup checklist. |
| **Sales** | Overview, by channel and by product (net revenue, units, channels side by side). |
| **Marketing** | Ads overview (spend and return by channel, biggest ad spends) and a Listings ads check that lists the listings where the ads cost more than the listing earns before ads. |
| **Operations** | **Automations** (switch on and set up jobs), **Dispatch & labels** (live view of the Flipkart label automation), **Returns & RTO** (why items came back, listings by return rate). |
| **Finance** | **P&L** per listing and per product, **Expenses**, **GST reports** (the server prepares last month's report and emails it). |
| **Catalogue** | **Products & costs** (add or edit a product; cost = buying price before GST + packing; template download and import) and **SKU mapping** (link a marketplace listing to your product, including packs such as "pack of 2"; the "unmapped" badge opens a dialog to map it). |
| **Upload reports** | Flipkart P&L report (.xlsx) and Flipkart ads report (.csv), Meesho catalog summary (.csv). Pick the month and year to upload for. |
| **Plan & billing, Settings, Profile** | Your plan and trial, status limits, and your account details. |

Also: one month and year selector that every page follows, a small info icon with a one-line plain-words explanation next to
each figure (Output GST, Net settlement and so on), search, CSV export on tables, light and dark theme, and a layout that works on a phone.

### Flipkart auto-labels (Operations > Automations)

A four-step setup (connect your Flipkart API app, box sizes and GST, printer, mode) and then a server job that checks for
new orders every few minutes, packs them, fetches the labels and has your packing-desk computer print them.

* **Modes:** *Test run* (only looks, changes nothing on Flipkart), *Assisted* (packs and prepares labels, you press "Print all"), *Full auto*.
* **Safety:** orders are marked ready to dispatch only after the print app confirms the print; orders you packed by hand are never touched;
  products marked "pack by hand" are skipped; a per-run limit, a daily limit, working hours, a gap between orders; failed prints retry three times.
* **Your Flipkart secret** is stored encrypted on the server and never sent to your computer.
* **Print app** (`com.ek.app.printagent`): a small Java program for the packing-desk computer. It signs in with its own client ID and secret
  (shown once, revocable), only connects out to tamqor.com, and prints what the server hands it. See [deploy/PRINT_APP.md](deploy/PRINT_APP.md).

### Public site and accounts

* Home page, features, how it works, an Orders & labels section, pricing, FAQ, terms and privacy pages, and a three-step "Try it" flow (add a SKU,
  upload reports, see your numbers; it asks you to sign up before showing results). Login and Register sit at the top right.
* **Sign in with Google** for sellers; a separate staff email login. During the beta, `SIGNUP_ALLOWED_EMAILS` can restrict who may sign up.
* **Each seller sees only their own data.**
* **Plans:** 15 days free, then Pro at ₹1,999 per month plus 18% GST, or Enterprise by enquiry. When a trial or plan ends, changes are blocked until it is renewed.
  Payment is taken by UPI or bank transfer and a staff member switches Pro on (there is no online payment yet).
* A staff-only page lists accounts and their plans, switches a plan on by hand after payment, and lists the "talk to us" requests.

### Background jobs on the server

| Job | When | Switch |
|---|---|---|
| Flipkart auto-label check, per seller | every minute it looks for sellers that are due | on by default (`autolabel.scheduler.enabled`) |
| Clear old label PDFs (history stays) | nightly 03:30 IST | `autolabel.cleanup-cron` |
| Monthly Flipkart GST report email | 11th, 09:00 IST | on by default; change the time with `gst.report.cron`, or set it to `-` to switch it off (needs mail set up and Flipkart Reports API partner access) |
| Original single-seller label agent (pack, label, print, ready to dispatch) | every `agent.interval` | off unless `agent.enabled=true` |
| Meesho auto-accept of pending orders | every 10 minutes | off unless `meesho.agent.enabled=true` (the login cookie expires and then has to be replaced) |

Failure alerts go by email to `alert.recipients` when a mail login is configured (`MAIL_USERNAME`, `MAIL_PASSWORD`).

### Older APIs still in the server

Customers, inventory and stock movements, sales orders, analytics, imports, commission and an OpenAI chat endpoint (`/api/mcp/...`, needs `OPENAI_API_KEY`)
are still in the code but the web app does not use them.

## Not available yet

* Inventory screen (shown as "Soon"), Ask Tamqor (the panel says it is not switched on and sends nothing).
* Amazon upload, Meesho auto-labels, "Sign in with Flipkart" for the auto-label setup.
* A one-click installer for the print app (today the jar is handed over with the first setup), and online payment for plans.
* The cloud auto-label module has been tested end to end against a stand-in Flipkart only, not yet against real Flipkart.
* `InventoryFlowTest` (17 tests) fails: it tests an old stock endpoint. Everything else passes.

## Where things are

```
sellora-ui/                    web app (React + Vite; the folder keeps its old name)
src/main/java/com/ek/app/      server: account, auth, pnl, autolabel, printagent, flipkart, meesho, ...
src/test/                      server tests
deploy/                        Dockerfile, Caddy, docker compose, backups, DEPLOY.md, PRINT_APP.md
```

The stand-alone label agent (no database, no Tamqor code) is a separate project, `label-agent`, kept beside this one with its own git repository.

## Run it locally

Needs Java 17 (the code generator fails on newer Java), Maven, Node and PostgreSQL.

```bash
# server (PostgreSQL on localhost:5432, database "nexo")
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
mvn spring-boot:run

# web app, in another terminal (http://localhost:5173, talks to the server on 8080)
cd sellora-ui && npm install && npm run dev
```

Tests: `mvn test` (server) and `cd sellora-ui && npm test && npm run lint && npm run build` (web app).

## Deploy

[deploy/DEPLOY.md](deploy/DEPLOY.md) is the step-by-step runbook for an AWS Lightsail server (Docker, Caddy for HTTPS, Postgres, backups).
Settings live in `deploy/.env` (copy `deploy/.env.example`): `DOMAIN`, `DB_*`, `JWT_SECRET`, `STAFF_ADMIN_*`, `GOOGLE_CLIENT_ID`,
`SIGNUP_ALLOWED_EMAILS` and `AUTOLABEL_SECRET_KEY` (encrypts sellers' Flipkart secrets; set it before the first seller connects and never change it).

## Flipkart environments (production / sandbox)

| Environment | Profile | Base URL | Credentials |
|---|---|---|---|
| Production | `prod` (or none, for local) | `https://api.flipkart.net` | `FLIPKART_APP_ID`, `FLIPKART_APP_SECRET` (or static `FLIPKART_TOKEN`) |
| Sandbox | `sandbox` | `FLIPKART_SANDBOX_BASE` (default `https://sandbox-api.flipkart.net`, **unverified**) | `FLIPKART_SANDBOX_APP_ID`, `FLIPKART_SANDBOX_APP_SECRET` |

Sandbox API reference / test orders: https://flipkart.github.io/fk-api-platform-docs/docs/mp-api_versioned/create-test-orders

* Run against the sandbox: `--spring.profiles.active=sandbox`. In this profile `POST /api/flipkart/sandbox/test-orders`
  (ADMIN) creates a sandbox test order (`POST /sellers/orders/sandbox/test_orders`); it does not exist in other profiles.
* The fulfilment agent (pack -> label -> print -> ready-to-dispatch) is **off by default**. Enable with `AGENT_ENABLED=true`.
  It packs real orders automatically in production, so try it in the sandbox first.
* Credentials can live in a git-ignored file, e.g. `config/application-local-secrets.properties`
  (`flipkart.api.app-id=...`, `flipkart.api.app-secret=...`), loaded with
  `--spring.config.additional-location=file:config/application-local-secrets.properties`.

## Running the label agent on another machine

Two ways, with the same settings:

* **Stand-alone jar (recommended for a packing-desk computer):** the separate `label-agent` project builds `label-agent.jar`.
  No database, no web server, no Tamqor code. Run `./build.sh`, copy `dist/`, then `./run-agent.sh 30m 1`.
* **This project's jar:** `target/ec-agent-0.0.1-SNAPSHOT.jar` started with `--agent.enabled=true`. The full server needs PostgreSQL; the
  database-free entry point `com.ek.agentonly.AgentOnlyApplication` does not.

```bash
java -jar label-agent.jar --agent.interval=30m --agent.orders=1 \
  --spring.config.additional-location=file:/path/to/secrets.properties
```

| Setting (flag or env var) | Default | Meaning |
|---|---|---|
| `--agent.enabled` / `AGENT_ENABLED` | `false` here, `true` in the stand-alone jar | Master switch. The agent packs real Flipkart orders automatically when `true` and not in the sandbox profile. |
| `--agent.interval` / `AGENT_INTERVAL` | `30m` | Pause between runs, counted from when the previous run finished. Accepts `45s`, `30m`, `2h`, `PT30M`. |
| `--agent.orders` / `AGENT_ORDERS` | `1` | Most shipments handled **per run in total** (resumed + newly packed), max 20. |
| `--agent.initial-delay` | `10s` | Wait before the first run after startup. |
| `--printer.name` | `TSC` | Part of the OS printer name (case-insensitive). The TSC driver must be installed on that machine. |
| `--printer.label-width-mm` / `--printer.label-height-mm` | `100` / `150` | Label stock size; set the same size in the printer driver. |
| `--printer.timeout-seconds` | `120` | How long to wait for the printer before the run is marked failed and retried. |

`secrets.properties` holds `flipkart.api.app-id` and `flipkart.api.app-secret` (sandbox profile: the `FLIPKART_SANDBOX_*` env vars).
Failure emails need `spring.mail.username`, `spring.mail.password` and `alert.recipients`.

The machine needs Java 17+, the printer attached and installed, and network access to `api.flipkart.net`.
