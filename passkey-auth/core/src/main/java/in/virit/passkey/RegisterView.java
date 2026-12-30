package in.virit.passkey;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.card.Card;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.HasDynamicTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.auth.AnonymousAllowed;

import org.vaadin.firitin.components.button.DefaultButton;

import java.util.List;
import java.util.Optional;

import static in.virit.passkey.Texts.text;

/**
 * The page an invited user opens from their registration link
 * ({@code /register?token=...}) to enroll their own passkey. The token is
 * validated server-side here so the invitee sees who the invitation is for, or a
 * clear message when the link is spent or expired.
 */
@AnonymousAllowed
@Route(value = "register", autoLayout = false)
public class RegisterView extends StandalonePage implements BeforeEnterObserver, HasDynamicTitle {

    private final UserStore users;

    public RegisterView(UserStore users, SignInHeader header) {
        super(header);
        this.users = users;
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        String token = event.getLocation().getQueryParameters().getParameters()
                .getOrDefault("token", List.of()).stream().findFirst().orElse(null);
        Optional<InviteToken> invite = token == null ? Optional.empty()
                : users.findInvite(token).filter(InviteToken::valid);
        setCard(invite.map(i -> (Card) new InviteCard(token, i)).orElseGet(InvalidCard::new));
    }

    /** A valid invitation: show who it is for and enroll the passkey. */
    static class InviteCard extends Card {
        InviteCard(String token, InviteToken invite) {
            LoginView.setCardWidth(this);
            var who = invite.displayName() == null || invite.displayName().isBlank()
                    ? invite.username() : invite.displayName() + " (" + invite.username() + ")";
            add(new ContentColumn(new H1(text("invitation.title")),
                    new Paragraph(text("invitation.intro", who)),
                    new RegisterButton(token, invite),
                    new LoginView.InsecureConnectionWarning()));
        }

        /** Runs the registration ceremony against the invite-gated endpoints, then signs in. */
        static class RegisterButton extends DefaultButton {
            RegisterButton(String token, InviteToken invite) {
                super(text("invitation.button"), e -> PasskeyClient.register(
                                Registration.OPTIONS_PATH + "/" + token,
                                Registration.REGISTER_PATH + "/" + token,
                                invite.username(), invite.displayName(), null)
                        .whenComplete((ok, err) -> {
                            UI ui = UI.getCurrent();
                            ui.access(() -> {
                                if (Boolean.TRUE.equals(ok)) {
                                    ui.getPage().setLocation("/");
                                } else {
                                    Notification.show(text("invitation.failed"),
                                            6000, Notification.Position.MIDDLE);
                                }
                            });
                        }));
            }
        }
    }

    /** A missing, spent or expired link. */
    static class InvalidCard extends Card {
        InvalidCard() {
            LoginView.setCardWidth(this);
            add(new H1(text("invitation.invalid.title")),
                    new Paragraph(text("invitation.invalid.text")));
        }
    }

    @Override
    public String getPageTitle() {
        return text("invitation.title");
    }
}
