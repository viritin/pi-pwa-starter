package in.virit.passkey;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.Menu;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.auth.AnonymousAllowed;

/**
 * A menu entry, shown only while signed in, that ends the session: it clears the
 * cached user and hands off to the platform's sign-out address, which ends the
 * sign-in and returns to the front page.
 */
@AnonymousAllowed
@Route(value = "logout", autoLayout = false)
@Menu(title = "Sign out", icon = "vaadin:sign-out", order = 91)
@PageTitle("Sign out")
public class LogoutView extends Div implements BeforeEnterObserver {

    private final PasskeyPlatform platform;

    public LogoutView(PasskeyPlatform platform) {
        this.platform = platform;
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        CurrentUser.clear();
        event.getUI().getPage().setLocation(platform.endpoints().signOut());
    }
}
