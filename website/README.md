# pravasa.com website

Static pages for pravasa.com. Google Play needs the first three as public URLs.

| Page | URL once hosted | Used for |
|---|---|---|
| `privacy.html` | https://pravasa.com/privacy.html | Play Console → App content → Privacy policy; the app's sign-up screen and Settings |
| `delete-account.html` | https://pravasa.com/delete-account.html | Play Console → App content → Data deletion |
| `terms.html` | https://pravasa.com/terms.html | The app's sign-up screen and Settings |
| `index.html` | https://pravasa.com | Home page |

The app's links are set in `mobile/lib/core/config/app_config.dart` (`privacyUrl`, `termsUrl`, `deleteAccountUrl`).

## Before publishing

Fill in every `[PLACEHOLDER]` in the HTML files:

- `[LEGAL ENTITY NAME]` and `[REGISTERED ADDRESS]`: the company or person that operates PRAVASA
- `[GRIEVANCE OFFICER NAME]`: required under Indian IT and data-protection rules
- `[EFFECTIVE DATE]`: the date you publish
- `[CITY]`: courts for disputes (Terms, section 13)

Then make sure `privacy@pravasa.com` and `support@pravasa.com` receive mail.

These texts are a starting draft written to match what the app actually does. Have a lawyer check them
before launch, especially the Terms (carpooling and the Motor Vehicles Act, liability, refunds).

## Hosting

Any static host works. Upload the files as they are; no build step is needed.

- **GitHub Pages**: push this folder to a repo, enable Pages and point pravasa.com's DNS at it.
- **Netlify or Cloudflare Pages**: drag and drop the folder, then add pravasa.com as the custom domain.

Check that each URL opens over HTTPS without logging in. Play rejects URLs that need a login or that are PDFs.
