package demo;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.ListItem;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.UnorderedList;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.Menu;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.router.RouterLink;
import com.vaadin.flow.server.auth.AnonymousAllowed;
import in.virit.passkey.CurrentUser;
import in.virit.passkey.LoginView;
import in.virit.passkey.ViewAccess;

/** Anyone reads the messages; writing one takes an account. */
@AnonymousAllowed
@Route("")
@Menu(title = "Guestbook", icon = "vaadin:book", order = 0)
public class GuestbookView extends VerticalLayout {

    private final Guestbook guestbook;
    private final ViewAccess access;
    private final Messages messages = new Messages();

    public GuestbookView(Guestbook guestbook, ViewAccess access) {
        this.guestbook = guestbook;
        this.access = access;
        add(new H1("Guestbook"));
        add(access.signedIn() ? new MessageForm() : new SignInHint());
        add(messages);
        messages.refresh();
    }

    class MessageForm extends HorizontalLayout {
        private final TextField text = new TextField("Your message");

        MessageForm() {
            setDefaultVerticalComponentAlignment(Alignment.BASELINE);
            add(text, new Button("Send", e -> send()));
        }

        private void send() {
            // Asked again: the account may be gone since the view was opened
            if (access.signedIn() && !text.isEmpty()) {
                String author = CurrentUser.get().map(CurrentUser.AuthUser::username).orElse("Someone");
                guestbook.add(new Guestbook.Message(author, text.getValue()));
                text.clear();
                messages.refresh();
            }
        }
    }

    static class SignInHint extends Paragraph {
        SignInHint() {
            add(new RouterLink("Sign in", LoginView.class));
            add(" to write a message.");
        }
    }

    class Messages extends UnorderedList {
        void refresh() {
            removeAll();
            guestbook.messages().forEach(m -> add(new ListItem(m.author() + ": " + m.text())));
        }
    }
}
