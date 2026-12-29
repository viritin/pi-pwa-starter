package in.virit.passkey;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Key;
import org.vaadin.firitin.components.button.DefaultButton;

/**
 * The primary button of a form that shares the page with other buttons. Enter
 * presses it only from within the form, where {@link DefaultButton} would take the
 * key from the whole page.
 */
class FormButton extends DefaultButton {

    FormButton(String text, Component form, Runnable action) {
        super(text, e -> action.run());
        setEnterShortcutEnabled(false);
        addClickShortcut(Key.ENTER).listenOn(form);
    }
}
