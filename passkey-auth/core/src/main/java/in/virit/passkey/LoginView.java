package in.virit.passkey;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.card.Card;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.textfield.Autocomplete;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.Menu;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.QueryParameters;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.auth.AnonymousAllowed;
import org.vaadin.firitin.components.button.DefaultButton;
import org.vaadin.firitin.util.style.VaadinCssProps;

import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Passwordless sign-in. Normally a single "Sign in" button that
 * lets the browser offer any passkey registered for this device (discoverable
 * credentials). Before the first passkey exists it doubles as the one-time setup
 * screen for enrolling the first administrator, and with open registration it
 * offers creating an account next to signing in.
 */
@AnonymousAllowed
@Route(value = "login", autoLayout = false)
@Menu(title = "Sign in", icon = "vaadin:sign-in", order = 90)
@PageTitle("Sign in")
public class LoginView extends StandalonePage implements BeforeEnterObserver {

    /** Where to go once signed in: a path in this app, without the leading slash. */
    private static final Pattern RETURN_PATH = Pattern.compile("[A-Za-z0-9._~/-]*");
    private static final String RETURN_KEY = LoginView.class.getName() + ".return";
    /** The query parameter naming the view to return to, set by {@link #rerouteToSignIn}. */
    private static final String CONTINUE = "continue";

    /** How a passkey is used, in words that need no knowledge of passkeys; follows "sign in ...". */
    static final String LIKE_UNLOCKING = "the same way you unlock your device: fingerprint, face or PIN";

    /** Shown while there is no administrator, otherwise null. */
    private SignUpCard firstAdmin;

    public LoginView(AuthConfig auth, Registration registration, PasskeyPlatform platform) {
        if (auth.bootstrapMode()) {
            auth.announceSetup();
            firstAdmin = SignUpCard.firstAdmin(registration);
            add(firstAdmin);
        } else if (auth.openRegistration()) {
            add(new SignInCard(platform, true), SignUpCard.open(registration));
        } else {
            add(new SignInCard(platform, false));
        }
    }

    /** One width for the cards on the sign-in pages, so stacked ones line up; never wider than the screen. */
    static void setCardWidth(Card card) {
        card.setWidth("24rem");
        card.setMaxWidth("100%");
    }

    /**
     * Sends a visitor who needs to sign in to this page,
     * and back to the view they asked for once signed in.
     */
    public static void rerouteToSignIn(BeforeEnterEvent event) {
        event.forwardTo("login", QueryParameters.of(CONTINUE, event.getLocation().getPath()));
    }

    /**
     * Remembers where the visitor came from, to return there once signed in: the
     * view named by {@link #rerouteToSignIn}, or else the view they were on when
     * they opened this page (a sign-in link or the menu). A page loaded directly,
     * or the sign-in pages themselves, return to the front page.
     */
    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        if (firstAdmin != null) {
            event.getLocation().getQueryParameters().getSingleParameter(SetupCode.PARAMETER)
                    .ifPresent(firstAdmin.setupCode::setValue);
        }
        String target = event.getLocation().getQueryParameters().getSingleParameter(CONTINUE)
                .orElseGet(() -> event.getUI().getInternals().getActiveViewLocation().getPath());
        if (target.equals("login") || target.equals("logout") || target.equals("register")
                || !RETURN_PATH.matcher(target).matches()) {
            target = "";
        }
        ComponentUtil.setData(event.getUI(), RETURN_KEY, target.replaceFirst("^/+", ""));
    }

    /**
     * Reloads from the server, so the sign-in made by the ceremony is picked
     * up, at the view the visitor came from. Only a path of this app: a leading
     * slash and the pattern above keep it on this origin.
     */
    private static void returnFromSignIn(UI ui) {
        Object target = ComponentUtil.getData(ui, RETURN_KEY);
        ui.getPage().setLocation("/" + (target == null ? "" : target));
    }

    private static void afterCeremony(boolean ok, String failureMessage) {
        UI ui = UI.getCurrent();
        ui.access(() -> {
            if (ok) {
                returnFromSignIn(ui);
            } else {
                Notification.show(failureMessage, 6000, Notification.Position.MIDDLE);
            }
        });
    }

    /** The ordinary case: sign in with an existing passkey. */
    static class SignInCard extends Card {
        /** @param openRegistration whether an account can be created on the same page */
        SignInCard(PasskeyPlatform platform, boolean openRegistration) {
            setCardWidth(this);
            add(new ContentColumn(new H1("Sign in"),
                    new Lead("Sign in with your passkey, " + LIKE_UNLOCKING + "."),
                    new SignInButton(platform, openRegistration
                            ? "Signing in didn't work. Try again, or create a new account below."
                            : "Signing in didn't work. Try again. If your passkey is on a device "
                            + "you no longer have, ask for a new invitation link."),
                    new Footnote(openRegistration ? "" : "First time here? Ask for an invitation link."),
                    new InsecureConnectionWarning()));
        }

        /** The line under the heading, close to it. */
        static class Lead extends Paragraph {
            Lead(String text) {
                super(text);
                getStyle().setMarginTop("0");
            }
        }

        static class SignInButton extends DefaultButton {
            SignInButton(PasskeyPlatform platform, String failureMessage) {
                super("Sign in", e -> PasskeyClient.login(platform.endpoints()).whenComplete((ok, err) ->
                        afterCeremony(Boolean.TRUE.equals(ok), failureMessage)));
                setId("sign-in-passkey");
            }
        }
    }

    /**
     * A username and a passkey make an account: the first administrator's while no
     * passkey exists, or anyone's under open registration. The server decides the
     * roles; this form only asks for the name.
     */
    static class SignUpCard extends Card {
        private final UsernameField username;
        /** Only the first administrator is asked for one; an open account goes by its username. */
        private final TextField displayName;
        private final SetupCodeField setupCode = new SetupCodeField();
        private final Function<String, String> problem;
        private final Function<String, String> setupCodeProblem;
        private final String failureMessage;

        static SignUpCard firstAdmin(Registration registration) {
            return new SignUpCard("Set up sign-in",
                    "No one is registered yet. Enter the setup code from the log of the server and "
                            + "create the first administrator. You will then sign in with a passkey, "
                            + LIKE_UNLOCKING + ".",
                    "Administrator username", "Create administrator passkey", "first-admin", true,
                    name -> null, registration::setupCodeProblem, "Could not create the administrator passkey.");
        }

        static SignUpCard open(Registration registration) {
            return new SignUpCard("New here?",
                    "Pick a username and create a passkey. After that you sign in "
                            + LIKE_UNLOCKING + ". No password, no email.",
                    "Username", "Create account", "sign-up", false,
                    registration::openRegistrationProblem, code -> null, "Could not create the account.");
        }

        private SignUpCard(String title, String intro, String usernameLabel, String createText, String idPrefix,
                           boolean firstAdmin, Function<String, String> problem,
                           Function<String, String> setupCodeProblem, String failureMessage) {
            this.problem = problem;
            this.setupCodeProblem = setupCodeProblem;
            this.failureMessage = failureMessage;
            username = new UsernameField(usernameLabel, idPrefix + "-username");
            displayName = new DisplayNameField();
            displayName.setVisible(firstAdmin);
            setupCode.setVisible(firstAdmin);
            setCardWidth(this);
            var content = new ContentColumn(new H1(title), new Paragraph(intro),
                    setupCode, username, displayName, new CreateButton(createText, idPrefix + "-create"));
            if (firstAdmin) {
                // Under open registration the sign-in card above already has it
                content.add(new InsecureConnectionWarning());
            }
            add(content);
        }

        private void create() {
            String user = username.getValue() == null ? "" : username.getValue().trim();
            if (user.isBlank() || username.isInvalid()) {
                username.setInvalid(true);
                return;
            }
            // Ask the server's rules first, so a taken name says so instead of failing the ceremony
            String reason = problem.apply(user);
            if (reason != null) {
                username.setErrorMessage(reason);
                username.setInvalid(true);
                return;
            }
            String codeProblem = setupCodeProblem.apply(setupCode.getValue());
            if (codeProblem != null) {
                setupCode.setErrorMessage(codeProblem);
                setupCode.setInvalid(true);
                return;
            }
            setupCode.setInvalid(false);
            PasskeyClient.register(Registration.OPTIONS_PATH, Registration.REGISTER_PATH, user, displayName.getValue(),
                            setupCode.getValue())
                    .whenComplete((ok, err) -> afterCeremony(Boolean.TRUE.equals(ok), failureMessage));
        }

        static class SetupCodeField extends TextField {
            SetupCodeField() {
                super("Setup code");
                setId("first-admin-setup-code");
                setAutocomplete(Autocomplete.OFF);
                setRequired(true);
                setWidthFull();
            }
        }

        static class DisplayNameField extends TextField {
            DisplayNameField() {
                super("Display name");
                setWidthFull();
            }
        }

        static class UsernameField extends TextField {
            UsernameField(String label, String id) {
                super(label);
                setId(id);
                setHelperText("Letters, numbers, dot, dash and underscore.");
                setPattern("[a-zA-Z0-9._-]+");
                setMaxLength(32);
                setRequired(true);
                setWidthFull();
            }
        }

        class CreateButton extends DefaultButton {
            CreateButton(String text, String id) {
                super(text, SignUpCard.this::create);
                setId(id);
            }
        }
    }

    /** A quiet line at the bottom of a card; an empty one takes no room. */
    static class Footnote extends Paragraph {
        Footnote(String text) {
            super(text);
            setVisible(!text.isEmpty());
            getStyle().setFontSize(".8rem").setColor(VaadinCssProps.TEXT_COLOR_SECONDARY.var()).setMarginBottom("0");
        }
    }

    /**
     * Tells when the page was opened without a secure connection, where browsers
     * do not offer passkeys at all. Otherwise it is not shown: on HTTPS, and on
     * localhost while developing.
     */
    static class InsecureConnectionWarning extends Paragraph {
        InsecureConnectionWarning() {
            super("This page was opened without a secure connection (HTTPS), so passkeys do not work here.");
            setVisible(false);
            // Lumo's colour for errors, or one that reads on light and dark where the theme is another
            getStyle().setFontSize(".8rem").setColor("var(--lumo-error-text-color, #d0342c)").setMarginBottom("0");
        }

        @Override
        protected void onAttach(AttachEvent attachEvent) {
            super.onAttach(attachEvent);
            // Asked through the page: a hidden component runs no JavaScript of its own
            attachEvent.getUI().getPage().executeJs("return window.isSecureContext")
                    .then(Boolean.class, secure -> setVisible(!secure));
        }
    }
}
