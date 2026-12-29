package demo;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.Menu;
import com.vaadin.flow.router.Route;
import in.virit.passkey.ViewAccess;
import jakarta.annotation.security.RolesAllowed;

/** For people an administrator has made moderators in the Users view. */
@RolesAllowed("moderator")
@Route("moderation")
@Menu(title = "Moderation", icon = "vaadin:eraser", order = 2)
public class ModerationView extends VerticalLayout {

    public ModerationView(Guestbook guestbook, ViewAccess access) {
        add(new H1("Moderation"), new Button("Remove all messages", e -> {
            if (access.hasRole("moderator")) {
                guestbook.clear();
                Notification.show("Messages removed");
            }
        }));
    }
}
