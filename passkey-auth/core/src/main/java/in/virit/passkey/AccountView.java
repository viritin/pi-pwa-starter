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
import com.vaadin.flow.router.HasDynamicTitle;
import com.vaadin.flow.router.Menu;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.PermitAll;


import static in.virit.passkey.Texts.text;

/**
 * The signed-in user's own details: who they are, their passkeys, when the
 * account goes if accounts expire, and a way to delete it now.
 */
@PermitAll
@Route("account")
@Menu(title = "My account", icon = "vaadin:user", order = 89)
public class AccountView extends VerticalLayout implements HasDynamicTitle {

    private final UserStore users;
    private final PasskeyPlatform platform;

    public AccountView(UserStore users, AccountExpiry expiry, PasskeyPlatform platform) {
        this.users = users;
        this.platform = platform;
        add(new H1(text("menu.account")));
        CurrentUser.get().flatMap(signedIn -> users.find(signedIn.username())).ifPresentOrElse(user -> add(
                new ProfileCard(user),
                new PasskeysCard(user),
                new DeleteCard(user, expiry)),
                () -> add(new Paragraph(text("account.gone"))));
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
            setTitle(text("users.passkeys"));
            setWidthFull();
            add(new Paragraph(text("account.passkeys.text")), new PasskeyList(user));
        }

        static class PasskeyList extends UnorderedList {
            PasskeyList(User user) {
                user.credentials().forEach(c -> add(new ListItem(
                        text("account.passkey", Texts.dateAndTime(c.createdAt())))));
            }
        }
    }

    /** When the account goes on its own, and deleting it now. */
    class DeleteCard extends Card {
        DeleteCard(User user, AccountExpiry expiry) {
            setTitle(text("account.delete.title"));
            setWidthFull();
            if (users.isOnlyAdmin(user)) {
                add(new Paragraph(text("account.delete.only-admin")));
                return;
            }
            add(new Paragraph(expiry.expiresAt(user)
                    .map(at -> text("account.delete.on", Texts.dateAndTime(at)))
                    .orElseGet(() -> text("account.delete.text"))));
            add(new DeleteButton(user));
            add(new Paragraph(text("account.delete.keeps")));
        }

        class DeleteConfirmation extends ConfirmDialog {
            DeleteConfirmation(User user) {
                super(text("account.delete.confirm.title"),
                        text("account.delete.confirm.text", user.username()),
                        text("account.delete.confirm.button"), confirmed -> {
                    users.delete(user.username());
                    // Out through the platform's sign-out, which ends the sign-in too
                    CurrentUser.clear();
                    UI.getCurrent().getPage().setLocation(platform.endpoints().signOut());
                });
                setCancelable(true);
                setCancelText(text("cancel"));
                setConfirmButtonTheme("error primary");
            }
        }

        class DeleteButton extends Button {
            DeleteButton(User user) {
                super(text("account.delete.button"), VaadinIcon.TRASH.create(), e -> new DeleteConfirmation(user).open());
                addThemeVariants(ButtonVariant.LUMO_ERROR);
            }
        }
    }

    @Override
    public String getPageTitle() {
        return text("menu.account");
    }
}
