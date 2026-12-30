package in.virit.passkey;

import com.vaadin.flow.component.Component;

/**
 * What is shown at the top of the card on the sign-in and invitation pages. By
 * default the application's name and icon, from {@code passkey.app-name} and
 * {@code passkey.app-icon}. For anything else the application has a bean of its own:
 * <pre>{@code
 * @Component // or @ApplicationScoped on Quarkus
 * class Welcome implements SignInHeader {
 *     public Component create() {
 *         return new VerticalLayout(new Image("/images/logo.svg", "Acme"), new Span("For the staff of Acme"));
 *     }
 * }
 * }</pre>
 * It is centred. These pages are open to everyone, also before signing in.
 */
@FunctionalInterface
public interface SignInHeader {

    /** A new component each time, as each page needs its own; null for nothing. */
    Component create();
}
