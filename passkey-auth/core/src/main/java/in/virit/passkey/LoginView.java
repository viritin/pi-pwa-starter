package in.virit.passkey;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.textfield.Autocomplete;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.dom.Style;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.HasDynamicTitle;
import com.vaadin.flow.router.Menu;
import com.vaadin.flow.router.QueryParameters;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.auth.AnonymousAllowed;
import org.vaadin.firitin.components.button.DefaultButton;
import org.vaadin.firitin.util.style.VaadinCssProps;

import java.util.function.Function;
import java.util.regex.Pattern;

import static in.virit.passkey.Texts.text;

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
public class LoginView extends StandalonePage implements BeforeEnterObserver, HasDynamicTitle {

    /** Where to go once signed in: a path in this app, without the leading slash. */
    private static final Pattern RETURN_PATH = Pattern.compile("[A-Za-z0-9._~/-]*");
    private static final String RETURN_KEY = LoginView.class.getName() + ".return";
    /** The query parameter naming the view to return to, set by {@link #rerouteToSignIn}. */
    private static final String CONTINUE = "continue";

    /** Shown while there is no administrator, otherwise null. */
    private SignUpCard firstAdmin;

    public LoginView(AuthConfig auth, Registration registration, PasskeyPlatform platform, SignInHeader header) {
        if (auth.bootstrapMode()) {
            auth.announceSetup();
            firstAdmin = SignUpCard.firstAdmin(header.create(), registration);
            add(firstAdmin);
        } else if (auth.openRegistration()) {
            add(new SignInCard(header.create(), platform, true), SignUpCard.open(registration));
        } else {
            add(new SignInCard(header.create(), platform, false));
        }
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
    static class SignInCard extends PageCard {
        /** @param openRegistration whether an account can be created on the same page */
        SignInCard(Component header, PasskeyPlatform platform, boolean openRegistration) {
            super(header, text("sign-in.title"), text("sign-in.intro"));
            addContent(new SignInButton(platform, text(openRegistration
                            ? "sign-in.failed-open" : "sign-in.failed")),
                    new Footnote(openRegistration ? "" : text("sign-in.no-account")),
                    new InsecureConnectionWarning());
        }

        static class SignInButton extends DefaultButton {
            SignInButton(PasskeyPlatform platform, String failureMessage) {
                super(text("sign-in.button"), e -> PasskeyClient.login(platform.endpoints()).whenComplete((result, err) ->
                        afterCeremony(result == PasskeyClient.SignIn.OK,
                                result == PasskeyClient.SignIn.UNKNOWN_PASSKEY ? text("sign-in.unknown") : failureMessage)));
                setId("sign-in-passkey");
                setWidthFull();
            }
        }
    }

    /**
     * A username and a passkey make an account: the first administrator's while no
     * passkey exists, or anyone's under open registration. The server decides the
     * roles; this form only asks for the name.
     */
    static class SignUpCard extends PageCard {
        private final UsernameField username;
        /** Only the first administrator is asked for one; an open account goes by its username. */
        private final TextField displayName;
        private final SetupCodeField setupCode = new SetupCodeField();
        private final Function<String, String> problem;
        private final Function<String, String> setupCodeProblem;
        private final String failureMessage;

        static SignUpCard firstAdmin(Component header, Registration registration) {
            return new SignUpCard(header, "setup", text("setup.username"), "first-admin", true,
                    name -> null, registration::setupCodeProblem);
        }

        static SignUpCard open(Registration registration) {
            // The sign-in card above has the header already
            return new SignUpCard(null, "sign-up", text("username"), "sign-up", false,
                    registration::openRegistrationProblem, code -> null);
        }

        /** @param texts what the keys of this card's texts start with */
        private SignUpCard(Component header, String texts, String usernameLabel, String idPrefix,
                           boolean firstAdmin, Function<String, String> problem,
                           Function<String, String> setupCodeProblem) {
            super(header, text(texts + ".title"), text(texts + ".intro"));
            this.problem = problem;
            this.setupCodeProblem = setupCodeProblem;
            this.failureMessage = text(texts + ".failed");
            username = new UsernameField(usernameLabel, idPrefix + "-username");
            displayName = new DisplayNameField();
            displayName.setVisible(firstAdmin);
            setupCode.setVisible(firstAdmin);
            addContent(setupCode, username, displayName, new CreateButton(text(texts + ".button"), idPrefix + "-create"));
            if (firstAdmin) {
                // Under open registration the sign-in card above already has it
                addContent(new InsecureConnectionWarning());
            }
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
                username.setErrorMessage(text(reason));
                username.setInvalid(true);
                return;
            }
            String codeProblem = setupCodeProblem.apply(setupCode.getValue());
            if (codeProblem != null) {
                setupCode.setErrorMessage(text(codeProblem));
                setupCode.setInvalid(true);
                return;
            }
            setupCode.setInvalid(false);
            PasskeyClient.register(Registration.OPTIONS_PATH, Registration.REGISTER_PATH, user, displayName.getValue(),
                            setupCode.getValue())
                    .whenComplete((ok, err) -> afterCeremony(Boolean.TRUE.equals(ok), failureMessage));
        }

        /** As wide as the card, and with its label on the left, not centred like the texts. */
        static class FormField extends TextField {
            FormField(String label) {
                super(label);
                setWidthFull();
                getStyle().setTextAlign(Style.TextAlign.LEFT);
            }
        }

        static class SetupCodeField extends FormField {
            SetupCodeField() {
                super(text("setup.code"));
                setId("first-admin-setup-code");
                setAutocomplete(Autocomplete.OFF);
                setRequired(true);
            }
        }

        static class DisplayNameField extends FormField {
            DisplayNameField() {
                super(text("display-name"));
            }
        }

        static class UsernameField extends FormField {
            UsernameField(String label, String id) {
                super(label);
                setId(id);
                setHelperText(text("username.help"));
                setPattern("[a-zA-Z0-9._-]+");
                setMaxLength(32);
                setRequired(true);
            }
        }

        class CreateButton extends DefaultButton {
            CreateButton(String text, String id) {
                super(text, SignUpCard.this::create);
                setId(id);
                setWidthFull();
                getStyle().setMarginTop(".5rem");
            }
        }
    }

    /** A quiet line at the bottom of a card; an empty one takes no room. */
    static class Footnote extends Paragraph {
        Footnote(String text) {
            super(text);
            setVisible(!text.isEmpty());
            getStyle().setFontSize(".8rem").setColor(VaadinCssProps.TEXT_COLOR_SECONDARY.var()).setMargin(".5rem 0 0");
        }
    }

    /**
     * Tells when the page was opened without a secure connection, where browsers
     * do not offer passkeys at all. Otherwise it is not shown: on HTTPS, and on
     * localhost while developing.
     */
    static class InsecureConnectionWarning extends Paragraph {
        InsecureConnectionWarning() {
            super(text("insecure"));
            setVisible(false);
            // Lumo's colour for errors, or one that reads on light and dark where the theme is another
            getStyle().setFontSize(".8rem").setColor("var(--lumo-error-text-color, #d0342c)").setMargin(".5rem 0 0");
        }

        @Override
        protected void onAttach(AttachEvent attachEvent) {
            super.onAttach(attachEvent);
            // Asked through the page: a hidden component runs no JavaScript of its own
            attachEvent.getUI().getPage().executeJs("return window.isSecureContext")
                    .then(Boolean.class, secure -> setVisible(!secure));
        }
    }

    @Override
    public String getPageTitle() {
        return text("menu.sign-in");
    }
}
