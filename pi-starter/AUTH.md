# Authentication

This app can require **passwordless sign-in with passkeys (WebAuthn)**. The feature
is the **Passkey Auth** library, which comes along with pi-helpers, and is
documented in [its README](../passkey-auth/README.md); where that says `passkey.*`,
use the `starter.auth.*` keys here. It is **off by default**.

Turn it on:

```properties
starter.auth.enabled=true
```

Then start the app and open the link in its log. It enrolls the first administrator,
who can then add users from **Users**. Passkeys need HTTPS
or `localhost` (see [HTTPS.md](HTTPS.md)).

What is app-specific here: `application.properties` carries the configuration. With
sign-in on, the views need it unless annotated otherwise; the front page is annotated
`@AnonymousAllowed`. `starter.auth.default-access=public` turns that around.
`TopLayout` shapes the menu by what the visitor may open.

To try the passkey ceremony end to end in a real browser on localhost:

```
./mvnw -Psimulation verify -Dit.test=PasskeyLoginIT
```
