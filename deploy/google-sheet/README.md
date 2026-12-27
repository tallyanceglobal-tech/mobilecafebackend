# Google Sheet copy of repair requests

Every repair request is copied to a Google Sheet:

- a new row is added when a customer books,
- the same row is updated when staff change the status or the customer leaves a review.

The sheet is a **one-way copy** for the shop's records: portal → sheet. Editing a cell in the sheet does not change the portal. Change statuses in the portal, which also emails (and WhatsApps) the customer. The database stays the source of truth, and the portal keeps working even if the sheet is down.

Every heading has a **filter arrow**: for example, click the arrow on **Status** to show only Pending or only Completed. Statuses are colour-coded, and the sheet grows by itself past Google's default 1,000 rows.

## One-time setup (about 10 minutes)

1. **Create the sheet.** In Google Drive, choose **New → Google Sheets**. Name it, for example, `AZ's Mobile Cafe – Repair Requests`.
   Use the Google account that should own the data, ideally the shop's account.
2. **Add the script.**
   1. In the sheet, open **Extensions → Apps Script**.
   2. Delete the sample code and paste all of [`AppsScript.gs`](AppsScript.gs).
   3. Click **Save** and name the project `Repair Requests Sync`.
3. **Run setup once.**
   1. In the function list at the top, choose `setup` and click **Run**.
   2. Google asks for permission. Click **Review permissions**, choose the account, then **Advanced → Go to Repair Requests Sync (unsafe) → Allow**. It says "unsafe" only because the script is your own and not published by Google.
   3. Open **Execution log**. Copy the line `GOOGLE_SHEET_SECRET=…`. The sheet now has a **Repair Requests** tab with headings.
4. **Deploy as a web app.**
   1. Click **Deploy → New deployment**, click the gear icon and choose **Web app**.
   2. Set **Execute as:** `Me`.
   3. Set **Who has access:** `Anyone`. The backend has no Google login, and the secret protects the sheet.
   4. Click **Deploy**, then copy the **Web app URL**. It ends in `/exec`.
   5. To check it, open that URL in a browser. It should say *"AZ's Mobile Cafe sheet sync is running."*
5. **Connect the server.** Add both values to `/opt/tallyance/env/az-mobile-nation.env`:
   ```
   GOOGLE_SHEET_WEBHOOK_URL=https://script.google.com/macros/s/…/exec
   GOOGLE_SHEET_SECRET=…
   ```
   Then run the **azmn-backend** Jenkins job so the backend reloads the file.
6. **Fill in past requests.** In the portal, open **Service Requests** and click **Sync sheet** once. New requests are added automatically from then on.

## Notes

- **Don't rename** the `Repair Requests` tab, and don't reorder its columns. You can add your own columns to the right, or extra tabs.
- **Updating the script** (when this file changes):
  1. Paste the new code over the old one in Apps Script and click **Save**.
  2. Run `setup` once. It keeps the secret and the data.
  3. Go to **Deploy → Manage deployments**, click the pencil, set **Version: New version**, then click **Deploy**.

  The URL stays the same. A *new deployment* would create a new URL.
- **New secret:** delete `SECRET` under **Project Settings → Script properties**, run `setup` again, and update the server env.
- **If a sync fails** (for example, Google is briefly down), the backend retries 3 times and logs `Google Sheet update failed`. **Sync sheet** repairs any gaps.
- **Sharing:** share the sheet only with people who should see customer phone numbers.
