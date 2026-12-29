# Passkey Auth

Passwordless sign-in with **passkeys (WebAuthn)** for Vaadin Flow applications on
Quarkus. Includes sign-in, first-administrator setup, invite links, open
self-registration for public demos, and views for each person's own account and for
user administration. Users and passkeys are stored as **plain JSON files**, so no
database is needed.

It builds on the first-party
[`quarkus-security-webauthn`](https://quarkus.io/guides/security-webauthn) extension,
which handles the WebAuthn crypto, challenges and the session cookie. All of the UI
is plain Vaadin views.

> Developed inside the [Pi Java PWA starter](../README.md), and pulled in there
> transitively through `pi-helpers`. It is meant to become a separately published
> library. Until then the package is still `in.virit.iot.pihelpers.auth` and the
> configuration keys start with `starter.`; both will probably be renamed on
> publication.

## Using it

```xml
<dependency>
    <groupId>in.virit.iot</groupId>
    <artifactId>passkey-auth</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

Not on Maven Central yet: install it from the repository root with
`./mvnw -pl passkey-auth install`.

It is **off by default**. With `starter.auth.enabled=false` nothing is enforced,
and the application behaves exactly as it would without the library. Turn it on with:

```properties
starter.auth.enabled=true
```

With auth on and no passkey registered yet, **Sign in** opens a one-time screen that
enrolls the **first administrator**. After that, an administrator uses the **Users**
view to create people and give each one a **single-use, expiring registration link**
(`/register?token=…`). The link is shared by hand (Web Share on phones, or copy and
paste), since no mail server is involved. Sign-in is usernameless: the browser offers
whichever passkey is registered on the device.

**Passkeys need a secure context:** HTTPS, or `localhost` during development.
`navigator.credentials` is not available over `http://…local` or a LAN IP. Set the
relying party in production:

```properties
quarkus.webauthn.relying-party.id=pi.example.org
quarkus.webauthn.origins=https://pi.example.org
```

## Configuration

| Key | Default | Meaning |
| --- | --- | --- |
| `starter.auth.enabled` | `false` | The single on/off switch. |
| `starter.auth.open-registration` | `false` | Anyone may create an account with a free username, always as an ordinary `user` (meant for public demos). Never active during bootstrap. |
| `starter.auth.max-users` | `500` | Cap on accounts created through open registration. |
| `starter.auth.account-retention` | – | Removes accounts this long after their first passkey (e.g. `P7D`); unset keeps accounts. |
| `starter.users-dir` | `~/.pipwa/users` | Where users, passkeys and invites are stored. |
| `starter.app.name` | `Pi App` | Application name used in invite share texts. |

## Wiring the gate in the application

Which routes are public depends on the application, so the library provides the
building blocks and the application enforces access, typically in its `@Layout`:

```java
public class TopLayout extends AppLayout implements BeforeEnterObserver {
    @Inject AuthConfig auth;

    @Override public void beforeEnter(BeforeEnterEvent e) {
        if (!auth.authEnabled()) return;            // off → app unchanged
        captureIdentity();                          // SecurityIdentity → CurrentUser
        var user = CurrentUser.get();
        if (e.getNavigationTarget() == AccountView.class && user.isEmpty()) {
            LoginView.rerouteToSignIn(e);           // returns here after sign-in
        } else if (e.getNavigationTarget() == UsersView.class
                && !user.map(AuthUser::isAdmin).orElse(false)) {
            e.rerouteTo(HomeView.class);
        }
    }
}
```

The identity is read from Quarkus's `SecurityIdentity` once, on a real HTTP request,
and cached in the `VaadinSession` as `CurrentUser`. Navigation therefore keeps working
over `@Push`, where no request identity exists. The starter's
[`TopLayout`](../pi-starter/src/main/java/in/virit/iot/TopLayout.java) is a complete,
working gate that also shapes the menu (`checkAccess`) around the sign-in state.

## Roles

Each user has a set of role names, which also become the Quarkus `SecurityIdentity`
roles. Two roles are used today:

- `admin`: may open **Users**. Given to the first administrator, and to people
  created in **Users** with the *Administrator* box ticked.
- `user`: everyone else, including open-registration accounts.

The roles are fixed when a user is created. Checking them in views is up to the
application (`CurrentUser.get().map(AuthUser::isAdmin)`, or `roles().contains(…)`).

## Classes

| Concern | Class |
| --- | --- |
| The on/off flag and bootstrap window | `AuthConfig` |
| File storage of users, passkeys, invites | `UserStore` |
| Extension ↔ storage bridge, roles | `FileWebAuthnUserProvider` |
| Invite-/bootstrap-gated registration endpoints | `PasskeyRoutes` |
| Browser side of the ceremony | `PasskeyClient` |
| The signed-in user in the session | `CurrentUser` |
| Sign-in / first-admin setup, sign-out, invite enrollment | `LoginView`, `LogoutView`, `RegisterView` |
| Your own account and passkeys | `AccountView` |
| Manage users, hand out invite links | `UsersView` |
| Removing expired open-registration accounts | `AccountExpiry` |

## Recovery and tests

Storage is plain files, so recovery is too. To reset a lost administrator, stop the
application and delete `<users-dir>/users/`; the next start is back in bootstrap mode.

`UserStore`, the invite lifecycle, account expiry and the impersonation guard are
covered by unit tests here. The registration endpoint and the full browser ceremony
(with a virtual authenticator) are covered by the starter's tests.
