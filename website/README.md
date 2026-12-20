# pravasa.com website

Static pages for pravasa.com.

| Page | URL once hosted | Used for |
|---|---|---|
| `delete-account.html` | https://pravasa.com/delete-account.html | Play Console → App content → **Data deletion** |
| `privacy.html` | https://pravasa.com/privacy.html | Redirects to the backend's Privacy Policy (`/legal/privacy`) |
| `terms.html` | https://pravasa.com/terms.html | Redirects to the backend's Terms of Service (`/legal/terms`) |
| `index.html` | https://pravasa.com | Home page |

## Terms of Service and Privacy Policy

The texts live in one place, the backend (`backend/src/main/resources/legal/`), and are served at
`/legal/terms` and `/legal/privacy`. The app, this website and the Play listing all show that one version.
The two pages here only redirect to `https://api.pravasa.com/legal/...`. If the backend ends up on another
domain, change the URL in both files.

Fill in the company name, address, support email, Grievance Officer and city through the `CARPOOL_LEGAL_*`
settings in `infrastructure/.env` (see `.env.example`), not in these files. For the Play Console's
**Privacy policy** field you can use either `https://pravasa.com/privacy.html` or the backend URL.

## Before publishing

- Check that `privacy@pravasa.com` (named on `delete-account.html`) receives mail, or change the address there.
- Email deletion requests are handled in the admin portal: Users → the user → **Delete account**, after
  confirming the request with a code sent to the registered number.
- Have a lawyer review the legal texts before launch.

## Hosting

Any static host works. Upload the files as they are; no build step is needed.

- **GitHub Pages**: push this folder to a repo, enable Pages and point pravasa.com's DNS at it.
- **Netlify or Cloudflare Pages**: drag and drop the folder, then add pravasa.com as the custom domain.

Check that each URL opens over HTTPS without logging in. Play rejects URLs that need a login or that are PDFs.
