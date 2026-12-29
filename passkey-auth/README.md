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
paste), since no mail server is involved. Deleting a user voids their links. Sign-in
is usernameless: the browser offers whichever passkey is registered on the device.

**Passkeys need a secure context:** HTTPS, or `localhost` during development.
`navigator.credentials` is not available over `http://…local` or a LAN IP. Set the
relying party in production:

```properties
quarkus.webauthn.relying-party.id=pi.example.org
quarkus.webauthn.origins=https://pi.example.org
# Only invited registration, through the library's own endpoints
quarkus.webauthn.enable-login-endpoint=true
quarkus.webauthn.enable-registration-endpoint=false
```

Also give the server a fixed `QUARKUS_HTTP_AUTH_SESSION_ENCRYPTION_KEY` (at least 16
random characters) in its environment. Without one, a restart signs everybody out.

## Configuration

| Key | Default | Meaning |
| --- | --- | --- |
| `starter.auth.enabled` | `false` | The single on/off switch. |
| `starter.auth.open-registration` | `false` | Off: only invited people get in, through the link an administrator gives them. On: anyone may create an account with a free username, always as an ordinary `user` (meant for public demos). Never active during bootstrap. |
| `starter.auth.default-access` | `signed-in` | Who may open a view without an access annotation: `signed-in` or `public`. |
| `starter.auth.roles` | – | The application's own roles, comma separated, offered in **Users**. |
| `starter.auth.max-users` | `500` | Cap on accounts created through open registration. |
| `starter.auth.account-retention` | – | Removes accounts this long after their first passkey (e.g. `P7D`); unset keeps accounts. |
| `starter.users-dir` | `~/.pipwa/users` | Where users, passkeys and invites are stored. |
| `starter.app.name` | `Pi App` | Application name used in invite share texts. |

## Who may open which view

The library's own **Users** and **My account** views get the application's frame when
its layout is annotated `@Layout`. The sign-in pages stand outside it, so put
`@StyleSheet` annotations on the `AppShellConfigurator`, not on the layout.

Annotate the views with the standard annotations; the library checks them on every
navigation, also for views outside the application's `@Layout`:

| Annotation | Who |
| --- | --- |
| `@AnonymousAllowed` | Anyone |
| `@PermitAll` | Anyone signed in |
| `@RolesAllowed("operator")` | People with one of the roles |
| `@DenyAll` | Nobody |
| none | Per `starter.auth.default-access`: signed-in people, or anyone |

A visitor who needs to sign in is sent to the sign-in page and back to the view
afterwards. Someone signed in without the role sees the ordinary "not found" page.
With `starter.auth.enabled=false` the annotations are not enforced.

The menu is the application's own; ask `ViewAccess` what belongs in it. With
Viritin's `MainLayout`:

```java
@Inject ViewAccess access;

@Override protected boolean checkAccess(NavigationItem item) {
    return access.inMenu(item.getNavigationTarget());
}
```

Inside a view that others see too, `access.signedIn()` and `access.hasRole("operator")`
tell whether to offer an action. Ask again where the action is carried out. Both are
true when sign-in is off, so the application then works in full for everyone.
`CurrentUser.get()` tells who is there.

**Files behind a view need their own check.** An annotation guards the view, not the
REST endpoint its images come from. Ask with the identity of the request:

```java
@Inject ViewAccess access;
@Inject SecurityIdentity identity;

@GET public Response image() {
    if (!access.hasRole(identity, User.USER)) return Response.status(401).build();
    // ... and send it with Cache-Control: private, never public
}
```

In a Vert.x route the identity comes from `QuarkusHttpUser.getSecurityIdentity(ctx, null)`.

**Views with `@RolesAllowed` that update from a background thread:** Quarkus checks
the annotation too, on each non-private method of the view class, against the current
HTTP request. A call from another thread (a sensor reading through `ui.access`), or
`onDetach` when a session expires, has no request and fails with
`ContextNotActiveException`. Keep such code in `private` methods or in an inner
component class, which Quarkus does not intercept.

## Roles

Everyone with an account has the role `user`. An `admin` may open **Users**: the first
administrator, and those another administrator makes one. List the application's own
roles to hand them out there as well:

```properties
starter.auth.roles=operator,viewer
```

Administrators choose the roles when creating a user, and change them later with the
edit button. A change applies on that person's next navigation; what is in their menu
follows on the next page load. The only administrator with a passkey can neither give
up the role nor be deleted.

With open registration nobody becomes an administrator by signing up. To have one,
enroll the first administrator with open registration off, then turn it on.

## Classes

| Concern | Class |
| --- | --- |
| The on/off flag and bootstrap window | `AuthConfig` |
| File storage of users, passkeys, invites | `UserStore` |
| Extension ↔ storage bridge, roles | `FileWebAuthnUserProvider` |
| Invite-/bootstrap-gated registration endpoints | `PasskeyRoutes` |
| Browser side of the ceremony | `PasskeyClient` |
| Who may open which view, and what is in the menu | `ViewAccess` |
| The signed-in user in the session | `CurrentUser` |
| Sign-in / first-admin setup, sign-out, invite enrollment | `LoginView`, `LogoutView`, `RegisterView` |
| Your own account and passkeys | `AccountView` |
| Manage users and their roles, hand out invite links | `UsersView` |
| Removing expired open-registration accounts | `AccountExpiry` |

## Recovery and tests

Storage is plain files, so recovery is too. To reset a lost administrator, stop the
application and delete `<users-dir>/users/`; the next start is back in bootstrap mode.

`UserStore`, the invite lifecycle and account expiry are covered by unit tests here.
View access, the registration endpoint, and the open-registration and invitation flows
in a real browser (with a virtual authenticator) are covered by the starter's tests.
