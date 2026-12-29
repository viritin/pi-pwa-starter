package in.virit.iot.pihelpers.auth;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.clipboard.Clipboard;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.webshare.ShareContent;
import com.vaadin.flow.component.webshare.WebShare;
import com.vaadin.flow.component.webshare.WebShareSupport;

import java.time.Duration;

/**
 * A button that mints a single-use registration link for a {@link User} and hands
 * it over the OS share sheet (Web Share API), with copy-to-clipboard as the
 * fallback where sharing is unavailable. All of the invite plumbing — token
 * creation, resolving the absolute URL, the share/copy dialog — is hidden here so
 * callers just drop it next to a user.
 */
public class InviteButton extends Button {

    /** How long a freshly minted invitation stays valid. */
    public static final Duration DEFAULT_VALIDITY = Duration.ofDays(7);

    public InviteButton(User user, UserStore users, String appName) {
        super("Invite link", VaadinIcon.SHARE.create());
        addClickListener(e -> offer(user, users, DEFAULT_VALIDITY, appName));
    }

    /**
     * Creates an invitation for the user and opens the share/copy dialog. Exposed
     * statically so a "create user" flow can offer the link right away, without a
     * button of its own.
     */
    public static void offer(User user, UserStore users, Duration validity, String appName) {
        InviteToken invite = users.createInvite(user.username(), user.displayName(), user.roles(), validity);
        // The absolute URL needs the browser's location; fetch it, then show the dialog.
        UI.getCurrent().getPage().fetchCurrentURL(url -> {
            String link = url.getProtocol() + "://" + url.getAuthority() + "/register?token=" + invite.token();
            new InviteDialog(user.username(), link, validity, appName).open();
        });
    }

    /** The link, a share button (armed for the user gesture) and a copy fallback. */
    private static class InviteDialog extends Dialog {
        InviteDialog(String username, String link, Duration validity, String appName) {
            setHeaderTitle("Registration link for " + username);
            var field = new LinkField(link);
            add(new ContentColumn(
                    new Paragraph("Send this single-use link to " + username
                            + ". It expires in " + validity.toDays() + " days."),
                    field));
            getFooter().add(new CopyButton(link, field),
                    new ShareButton(link, appName),
                    new Button("Close", e -> close()));
        }

        static class LinkField extends TextField {
            LinkField(String link) {
                setValue(link);
                setReadOnly(true);
                setWidthFull();
            }
        }

        /** Copies the link and says so; where the browser refuses, selects it for copying by hand. */
        static class CopyButton extends Button {
            CopyButton(String link, LinkField field) {
                super("Copy", VaadinIcon.COPY.create());
                Clipboard.onClick(this).writeText(link,
                        copied -> Notification.show("Link copied"),
                        error -> {
                            field.focus();
                            field.getElement().executeJs("this.inputElement.select()");
                            Notification.show("The browser did not allow copying. Copy the selected link yourself.");
                        });
            }
        }

        /**
         * Opens the native share sheet; hidden in browsers without one, such as
         * Firefox on a desktop. Web Share must fire within the click's
         * user-gesture window, so the button is armed here at construction.
         */
        static class ShareButton extends Button {
            ShareButton(String link, String appName) {
                super("Share", VaadinIcon.SHARE.create());
                addThemeVariants(ButtonVariant.LUMO_PRIMARY);
                WebShare.onClick(this).share(ShareContent.create()
                        .title(appName + " registration")
                        .text("You've been invited to " + appName + ". Set up your passkey:")
                        .url(link));
                bindVisible(WebShare.supportSignal().map(support -> support != WebShareSupport.UNSUPPORTED));
            }
        }
    }
}
