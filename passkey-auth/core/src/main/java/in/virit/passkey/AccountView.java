package in.virit.passkey;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.card.Card;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.ListItem;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.UnorderedList;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.Menu;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.PermitAll;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * The signed-in user's own details: who they are, their passkeys, when the
 * account goes if accounts expire, and a way to delete it now.
 */
@PermitAll
@Route("account")
@Menu(title = "My account", icon = "vaadin:user", order = 89)
@PageTitle("My account")
public class AccountView extends VerticalLayout {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm", Locale.ROOT);

    private final UserStore users;
    private final PasskeyPlatform platform;

    public AccountView(UserStore users, AccountExpiry expiry, PasskeyPlatform platform) {
        this.users = users;
        this.platform = platform;
        add(new H1("My account"));
        CurrentUser.get().flatMap(signedIn -> users.find(signedIn.username())).ifPresentOrElse(user -> add(
                new ProfileCard(user),
                new PasskeysCard(user),
                new DeleteCard(user, expiry)),
                () -> add(new Paragraph("This account no longer exists.")));
    }

    static String format(Instant instant) {
        return DATE.format(instant.atZone(ZoneId.systemDefault()));
    }

    /** The username, and the display name when it says something more. */
    static class ProfileCard extends Card {
        ProfileCard(User user) {
            setTitle(user.username());
            String displayName = user.displayName();
            if (displayName != null && !displayName.isBlank() && !displayName.equals(user.username())) {
                setSubtitle(new Paragraph(displayName));
            }
            setWidthFull();
        }
    }

    /** The passkeys that can sign in to this account, with when each was created. */
    static class PasskeysCard extends Card {
        PasskeysCard(User user) {
            setTitle("Passkeys");
            setWidthFull();
            add(new Paragraph("The private key of a passkey never leaves your device or its password "
                    + "manager; this server only keeps the public half."), new PasskeyList(user));
        }

        static class PasskeyList extends UnorderedList {
            PasskeyList(User user) {
                user.credentials().forEach(c -> add(new ListItem(
                        (c.label() == null ? "Passkey" : c.label()) + ", created " + format(c.createdAt()))));
            }
        }
    }

    /** When the account goes on its own, and deleting it now. */
    class DeleteCard extends Card {
        DeleteCard(User user, AccountExpiry expiry) {
            setTitle("Delete account");
            setWidthFull();
            if (users.isOnlyAdmin(user)) {
                add(new Paragraph("You are the only administrator. Make someone else one before deleting this account."));
                return;
            }
            add(new Paragraph(expiry.expiresAt(user)
                    .map(at -> "This account and its data are removed on " + format(at) + ". You can also delete it now.")
                    .orElse("Deleting removes the account and its data from this server.")));
            add(new DeleteButton(user));
            add(new Paragraph("The passkey stays in your device's password manager until you remove it there."));
        }

        class DeleteConfirmation extends ConfirmDialog {
            DeleteConfirmation(User user) {
                super("Delete your account?",
                        "Your account " + user.username() + " and its data are removed from this server.",
                        "Delete", confirmed -> {
                    users.delete(user.username());
                    // Out through the platform's sign-out, which ends the sign-in too
                    CurrentUser.clear();
                    UI.getCurrent().getPage().setLocation(platform.endpoints().signOut());
                });
                setCancelable(true);
                setConfirmButtonTheme("error primary");
            }
        }

        class DeleteButton extends Button {
            DeleteButton(User user) {
                super("Delete my account", VaadinIcon.TRASH.create(), e -> new DeleteConfirmation(user).open());
                addThemeVariants(ButtonVariant.LUMO_ERROR);
            }
        }
    }
}
