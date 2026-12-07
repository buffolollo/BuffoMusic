# Security policy

BuffoMusic is a private, personal project. It is not a hosted service and it has no
bug-bounty programme.

## Never commit
- `keystore.properties`, `*.jks`, `*.keystore`, `*.p12`, `*.pem`
- `local.properties`
- `.env`, `secrets.properties`
- logs or dumps containing tokens, URLs or API keys

These paths are covered by `.gitignore`. Jellyfin credentials and the BuffoMusicAPI
base URL/API key are entered at runtime and stored locally in AndroidX DataStore;
they are never part of the source tree.

## Reporting
If you find a security issue, contact the repository owner privately instead of
opening a public issue. Please include a short reproduction and avoid sharing real
credentials or personal data.
