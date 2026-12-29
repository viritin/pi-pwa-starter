package demo;

import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.Menu;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.PermitAll;

/** For anyone signed in. */
@PermitAll
@Route("members")
@Menu(title = "Members", icon = "vaadin:group", order = 1)
public class MembersView extends VerticalLayout {

    public MembersView() {
        add(new H1("Members only"), new Paragraph("You see this because you are signed in."));
    }
}
