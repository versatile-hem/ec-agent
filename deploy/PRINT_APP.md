# Tamqor print app (Flipkart auto-labels)

A small program that runs on the packing-desk computer next to the label printer. Flipkart packing happens on the Tamqor
server; this app only collects the finished label PDFs and prints them. It only connects **out** to Tamqor (HTTPS), so
nothing on the shop network has to be opened, and it never sees the seller's Flipkart credentials.

## What a seller does
1. In Tamqor: Operations > Automations > Flipkart auto-labels > Install. In step 3, choose **Create client ID and secret**
   (the secret is shown once).
2. On the packing-desk computer, put the three lines the page shows into a file called `tamqor-printer.properties`
   next to the app:

   ```
   server=https://tamqor.com
   client.id=tq_...
   client.secret=tqs_...
   ```
3. Start the app (needs Java 17 or newer):

   ```
   java -Dloader.main=com.ek.app.printagent.PrintAgentMain -cp tamqor.jar org.springframework.boot.loader.launch.PropertiesLauncher
   ```
   `tamqor.jar` is the normal build (`mvn package`) of this project. The page shows **Online** within about 15 seconds.
4. Printer name, label size, how often to check and how many labels at a time are all set on tamqor.com. Nothing to
   change on the computer.

Other commands: add `--list-printers` to see the printer names Java can see, or `--once` to run a single round.
To try it without a printer, add `print.mode=FOLDER` (and `print.folder=labels-out`) to the properties file: labels are
saved as PDF files instead of printed.

## Server setting
Set `AUTOLABEL_SECRET_KEY` in `deploy/.env` before the first seller connects Flipkart (see `.env.example`).
The server refuses to store a Flipkart secret on the cloud profile without it.

## Not built yet
A one-click installer (Windows .exe / Mac app) and a download link in the page. Today the jar is handed over with the first setup.
