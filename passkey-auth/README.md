# Passkey Auth

Sign-in with **passkeys instead of passwords** for Vaadin applications, on **Quarkus**
or **Spring Boot**. Add one dependency to get:

- sign-in with Face ID, a fingerprint, a PIN or a security key
- a one-time screen where the first administrator registers, with a code from the server's log
- a **Users** view: invite people with a single-use link, give them roles, remove them
- a **My account** view
- access rules for views with the standard annotations
- all of it in 13 languages

There are no passwords to store, leak or reset, and no mail server, database or
outside identity service to run. Users are kept as **plain JSON files**. It is meant for
applications that run on **one server**; with several, use a real identity provider.

> Not on Maven Central yet, and names may still change. Install it with
> `./mvnw -f passkey-auth/pom.xml install` from the repository root.

## Quick start

**Spring Boot**

```xml
<dependency>
    <groupId>in.virit</groupId>
    <artifactId>passkey-auth-spring-boot</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

**Quarkus**

```xml
<dependency>
    <groupId>in.virit</groupId>
    <artifactId>passkey-auth-quarkus</artifactId>
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

Start the application and open the link in its log:

```
There is no administrator yet. To register the first one, open
    http://localhost:8080/login?setup=7KQM-XW3T-9HRB
or enter the setup code 7KQM-XW3T-9HRB on the sign-in page.
```

You are now the administrator, and invite the others from **Users**. The code shows
that you have access to the server, so nobody else can claim a new application first.
It changes at each start and is not needed after this.

Then say who may open each view:

| Annotation | Who |
| --- | --- |
| `@AnonymousAllowed` | Anyone |
| `@PermitAll` | Anyone signed in |
| `@RolesAllowed("moderator")` | People with one of the roles |
| `@DenyAll` | Nobody |
| none | Per `passkey.default-access`: signed-in people, or anyone |

A visitor who needs to sign in is sent to the sign-in page and back to the view
afterwards. Someone signed in without the role sees the ordinary "not found" page.

Two small complete applications to copy from:
[demo-spring-boot](demo-spring-boot) and [demo-quarkus](demo-quarkus).

```sh
./mvnw -f passkey-auth/pom.xml install -DskipTests -DskipITs
java -jar passkey-auth/demo-spring-boot/target/passkey-auth-demo-spring-boot-0.1.0-SNAPSHOT.jar
java -jar passkey-auth/demo-quarkus/target/quarkus-app/quarkus-run.jar
```

Or in development mode, in the demo's folder, `../../mvnw spring-boot:run` or
`../../mvnw quarkus:dev`.

## Taking it to production

1. **Use HTTPS.** Browsers offer passkeys only over HTTPS, or on `localhost`. A plain
   `http://` address on the local network does not work.
2. **Set the public address.** Passkeys belong to its host name, so choose one to keep:
   changing it later makes every registered passkey useless.
   ```properties
   passkey.origin=https://app.example.org
   ```
3. **Choose where users are kept.** The default is a folder in the working directory.
   If the application starts in another place, it finds no users and asks for a first
   administrator again.
   ```properties
   passkey.users-dir=/var/lib/myapp/users
   ```
4. **Restarts.** On Quarkus, set `QUARKUS_HTTP_AUTH_SESSION_ENCRYPTION_KEY` (at least 16
   random characters) in the environment, or a restart signs everybody out. On Spring
   Boot sign-ins live in the HTTP session, so there a restart signs people out unless
   the application stores its sessions.

## Configuration

The same on both platforms:

| Key | Default | Meaning |
| --- | --- | --- |
| `passkey.origin` | `localhost` | The public address of the application. |
| `passkey.users-dir` | `passkey-users` | Where users, passkeys and invitations are stored. |
| `passkey.app-name` | – | The application's name: on the sign-in pages, in invitations, and in the browser when it creates a passkey. |
| `passkey.app-icon` | – | The icon on the sign-in pages: an address such as `/images/logo.svg`, or one of Vaadin's icons, such as `vaadin:book`. |
| `passkey.language` | – | Fixes the language of the library's texts, such as `fi`. See [Languages](#languages). |
| `passkey.roles` | – | The application's own roles, comma separated, offered in **Users**. |
| `passkey.default-access` | `signed-in` | Who may open a view without an access annotation: `signed-in` or `public`. |
| `passkey.setup-code` | new at each start | A fixed setup code, for when the log is hard to read. Keep it secret, and make it long. |
| `passkey.enabled` | `true` | Off: nothing is guarded, and the application works in full for everyone. |
| `passkey.open-registration` | `false` | On: anyone may create an account, always as an ordinary `user`. For public demos. |
| `passkey.max-users` | `500` | Cap on accounts created through open registration. |
| `passkey.account-retention` | – | Removes accounts this long after their first passkey, such as `7d`. |

On Quarkus these set up the WebAuthn extension too; its own `quarkus.webauthn.*` keys
win where given.

## The sign-in pages

Set `passkey.app-name` and `passkey.app-icon` to show the application's name and icon
above the sign-in and invitation cards. On Spring Boot the icon is let through without
signing in.

For anything else at the top of those pages, make a bean:

```java
@Component // on Quarkus @ApplicationScoped
class Welcome implements SignInHeader {
    @Override
    public com.vaadin.flow.component.Component create() {
        return new VerticalLayout(new Image("/images/logo.svg", "Acme"), new Span("For the staff of Acme"));
    }
}
```

It is shown in place of the name and icon. The pages are open to everyone; on Spring
Boot, files it uses other than `passkey.app-icon` need a rule of their own.

## Languages

English, Danish, Dutch, Finnish, French, German, Icelandic, Italian, Norwegian (Bokmål),
Polish, Portuguese, Spanish and Swedish.

The library speaks the application's language when it has one: when it has translations
(an `I18NProvider`), or has set the locale of the UI or session itself. Otherwise it goes
by the browser. English is used when there is nothing better. To decide yourself, set
`passkey.language` to a language, or to `ui` for always using the locale of the UI. That
is needed when an application without an `I18NProvider` lets people pick a language, as
picking the server's own cannot be told from not picking.

**To change a text or add a language,** put `passkey-auth.properties` (English) or
`passkey-auth_xx.properties` in the application's resources, in UTF-8, with only the
lines that differ. The keys are in
[messages.properties](core/src/main/resources/in/virit/passkey/messages.properties).

**In the menu,** the titles of the library's views come from `@Menu`, in English. Ask for
them in the visitor's language with
`access.menuText(entry.menuClass(), entry.title())`, or with Viritin's `MainLayout`:

```java
@Override protected String getMenuText(Class<?> view, String defaultText) {
    return access.menuText(view, defaultText);
}
```

## In the application

**The menu** is the application's own. Ask `ViewAccess` what belongs in it:

```java
MenuConfiguration.getMenuEntries().stream()
        .filter(entry -> access.inMenu(entry.menuClass()))
```

**The layout.** Annotate it with `@Layout` and the library's **Users** and **My account**
appear inside it. The sign-in pages stand outside, so put `@StyleSheet` annotations on
the `AppShellConfigurator`, not on the layout.

**Parts of a view.** `access.signedIn()` and `access.hasRole("moderator")` tell whether to
offer an action. Ask again where the action is carried out. `CurrentUser.get()` tells
who is there.

**Files and endpoints need their own check.** An annotation guards the view, not the
endpoint its images come from. Send them with `Cache-Control: private`, never `public`.

- *Spring Boot:* everything that is not a view or Vaadin's own resource needs a sign-in
  by default. For other rules, define the filter chain yourself:
  ```java
  @Bean
  SecurityFilterChain chain(HttpSecurity http, PasskeySecurity passkeys) throws Exception {
      return http
              .authorizeHttpRequests(requests -> requests.requestMatchers("/api/public/**").permitAll())
              .with(passkeys, Customizer.withDefaults())
              .build();
  }
  ```
  `@PreAuthorize("hasRole('moderator')")` and the like see the same roles.
- *Quarkus:* endpoints are open unless annotated, as always. `@Authenticated` and
  `@RolesAllowed` see the same roles. In code, use
  `access.hasRole(identity.getPrincipal(), "moderator")`.

**Removed users.** `UserStore.UserDeleted` is published as a CDI or Spring event, for
removing what the application keeps about them.

**Quarkus: `@RolesAllowed` views that update from a background thread.** Quarkus checks
the annotation also on each non-private method of the view class, against the current
HTTP request. A call from another thread, such as through `ui.access`, has no request
and fails with `ContextNotActiveException`. Keep such code in `private` methods or in an
inner component class.

## Roles

Everyone with an account has the role `user`, and an `admin` may open **Users**. Add
the application's own with `passkey.roles`. A change applies on that person's next
navigation or request, without signing in again; so does removing them. The only
administrator with a passkey can neither give up the role nor be removed.

With open registration nobody becomes an administrator by signing up. To have one,
register them with open registration off, then turn it on.

## If something is lost

- **A user lost their device:** make a new invitation link for them in **Users**.
- **The only administrator did:** stop the application and delete the `users` folder in
  `passkey.users-dir`. The next start asks for a first administrator again, with a new
  setup code in the log.

## How it is built

| Module | What |
| --- | --- |
| `core` | Views, users, invitations and access rules. Knows neither framework. |
| `quarkus` | On top of the first-party `quarkus-security-webauthn` extension. |
| `spring-boot` | On top of Spring Security's WebAuthn support, as an auto-configuration. |
| `demo-quarkus`, `demo-spring-boot` | The same small guestbook on each. |
| `integration-tests` | One story run in a real browser against both demos. |

The frameworks do the cryptography, the challenges and the sessions; the library adds
who may register, and everything people see. A port to another framework implements
`PasskeyPlatform` and the two registration endpoints that ask `Registration`.

The files are the same on both, so an application can change its framework and keep its
users. The exception is passkeys registered before version 0.1, which work on Quarkus only.

```sh
./mvnw -f passkey-auth/pom.xml verify
```
