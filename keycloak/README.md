# Keycloak (auth.job-tracker.in)

Authentication runs on a self-hosted Keycloak 26 container (`prod_keycloak`) on the droplet.
Users sign in with Google, brokered through Keycloak; the web app (next-auth) gets a Keycloak
access token and the API validates it against the `jobtracker` realm.

- Realm definition: `realm-jobtracker.json` — imported once on first start (`--import-realm`).
  After that the realm lives in the `keycloak` Postgres database; editing this file does **not**
  change an existing realm. Make the change in the admin console too (or delete the realm and restart).
- Known import quirk: the client roles inside `defaultRole` are NOT applied by `--import-realm`.
  After a fresh import, add them once (this was done on the server on 2026-12-02):
  ```sh
  docker exec -it prod_keycloak /opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080 --realm master --user admin
  docker exec prod_keycloak /opt/keycloak/bin/kcadm.sh add-roles -r jobtracker --rname default-roles-jobtracker \
    --cclientid jobtracker-api --rolename application.read --rolename application.write \
    --rolename application.delete --rolename company.manage
  ```
- Every user gets the `jobtracker-api` client roles (`application.read`, `application.write`,
  `application.delete`, `company.manage`) through the realm default role.
- Admin console: https://auth.job-tracker.in/admin (user `admin`, password = `KC_ADMIN_PASSWORD`).
  Public by choice; the master realm has brute-force protection (5 failures → lock, up to 15 min).
  Use a long admin password and consider OTP for the admin user.

## One-time server setup (before merging the Keycloak change to `main`)

1. **Google OAuth client** (Google Cloud Console → Credentials, the client Supabase used works):
   add the authorized redirect URI
   `https://auth.job-tracker.in/realms/jobtracker/broker/google/endpoint`

2. **Keycloak database** (the old one was dropped when Keycloak was removed):
   ```sh
   docker exec prod_postgres psql -U postgres -c "CREATE DATABASE keycloak;"
   ```

3. **New variables in `/opt/job-tracker/.env`**:
   ```sh
   KC_ADMIN_PASSWORD=<strong password>          # bootstrap admin for the console
   GOOGLE_CLIENT_ID=<Google OAuth client id>
   GOOGLE_CLIENT_SECRET=<Google OAuth client secret>
   ```
   `SUPABASE_ISSUER_URI` and `SUPABASE_JWKS_URI` can be removed after the switch.

4. **TLS certificate for auth.job-tracker.in**: certbot already renews it (webroot); nginx reads it
   from `/opt/job-tracker/ssl/auth/`:
   ```sh
   mkdir -p /opt/job-tracker/ssl/auth
   cp -L /etc/letsencrypt/live/auth.job-tracker.in/{fullchain,privkey}.pem /opt/job-tracker/ssl/auth/
   cat > /etc/letsencrypt/renewal-hooks/deploy/auth.sh <<'HOOK'
   #!/bin/sh
   # auth.job-tracker.in (Keycloak): copy the renewed certificate where prod_nginx reads it, then reload nginx.
   case "$RENEWED_LINEAGE" in
     */auth.job-tracker.in)
       cp -L "$RENEWED_LINEAGE/fullchain.pem" "$RENEWED_LINEAGE/privkey.pem" /opt/job-tracker/ssl/auth/
       docker exec prod_nginx nginx -s reload ;;
   esac
   HOOK
   chmod +x /etc/letsencrypt/renewal-hooks/deploy/auth.sh
   ```

5. **Start Keycloak ahead of the API switch** (optional, lets you test the login first):
   copy `docker-compose.yml`, `nginx.conf` and `keycloak/realm-jobtracker.json` from this branch to
   `/opt/job-tracker`, then `docker compose up -d keycloak && docker compose restart nginx`.
   Check https://auth.job-tracker.in/realms/jobtracker/.well-known/openid-configuration

## Cut-over order

1. Steps above done, Keycloak answering on auth.job-tracker.in.
2. Copy the jobtracker-ui client secret Keycloak generated (admin console → Clients → jobtracker-ui →
   Credentials) into Vercel as `KEYCLOAK_CLIENT_SECRET`, and set the other vars from job-tracker-ui's `.env.example`.
3. Merge the API change (`main` → CI deploys) and the UI change (Vercel deploys) together.
   Old Supabase tokens are rejected from then on, so users simply sign in again.
4. On each user's first Keycloak login their existing data is moved to their new Keycloak id,
   matched by Google-verified email (`UserService.findOrCreateUser`). Nothing to run by hand.

## Rollback

Revert the API and UI merges. Supabase still holds every user, and the email match moves data back
on their next Supabase login the same way.
