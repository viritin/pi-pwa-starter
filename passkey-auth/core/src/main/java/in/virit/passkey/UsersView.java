package in.virit.passkey;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.card.Card;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.dom.Style;
import com.vaadin.flow.router.Menu;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import org.vaadin.firitin.layouts.HorizontalFloatLayout;
import org.vaadin.firitin.util.ResizeObserver;
import org.vaadin.firitin.util.style.LumoProps;
import org.vaadin.firitin.util.style.VaadinCssProps;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Administration of passkey users: who exists, handing out registration links for
 * new people, changing their roles, and removing accounts. For administrators,
 * with {@code passkey.enabled=true}.
 */
@RolesAllowed(User.ADMIN)
@Route("users")
@Menu(title = "Users", icon = "vaadin:users", order = 5)
@PageTitle("Users")
public class UsersView extends VerticalLayout {

    private final UserStore users;
    private final AuthConfig auth;
    private final String appName;
    private final UserGrid grid = new UserGrid();

    public UsersView(UserStore users, AuthConfig auth) {
        this.users = users;
        this.auth = auth;
        this.appName = auth.appName();
        setSizeFull();

        add(new H1("Users"));
        if (auth.bootstrapMode()) {
            add(new StatusBanner("No passkey has been registered yet. The first person to sign in "
                    + "becomes the administrator."));
        }
        add(grid, new AddUserForm(), new LoginView.SecureContextHint());
        grid.refresh();
    }

    /**
     * Makes a change if the person at the screen is still an administrator (the
     * view may have been open since before they lost the role), and shows what the
     * store says if it refuses.
     */
    private boolean change(Runnable change) {
        boolean stillAdmin = CurrentUser.get().flatMap(me -> users.find(me.username()))
                .map(User::isAdmin).orElse(false);
        if (!stillAdmin) {
            Notification.show("You are no longer an administrator.");
            return false;
        }
        try {
            change.run();
            return true;
        } catch (IllegalStateException refused) {
            Notification.show(refused.getMessage());
            return false;
        } finally {
            grid.refresh();
        }
    }

    /**
     * The users, one per row with their edit, invite and delete actions. On a narrow
     * screen, a phone, the details fold into a single column, so a row fits
     * without scrolling sideways.
     */
    class UserGrid extends Grid<User> {
        /** Below this width the grid shows the compact columns. */
        private static final int COMPACT_BELOW_PX = 600;

        private final List<Column<User>> detailColumns = List.of(
                addColumn(User::username).setHeader("Username").setAutoWidth(true),
                addColumn(User::displayName).setHeader("Display name").setAutoWidth(true),
                addColumn(UserGrid::roles).setHeader("Roles").setAutoWidth(true),
                addColumn(UserGrid::passkeys).setHeader("Passkeys").setAutoWidth(true));
        private final Column<User> summaryColumn = addComponentColumn(UserSummary::new).setHeader("User");

        UserGrid() {
            super(User.class, false);
            summaryColumn.setVisible(false);
            addComponentColumn(RowActions::new).setAutoWidth(true).setFlexGrow(0);
            ResizeObserver.get().observe(this, size -> setCompact(size.width() < COMPACT_BELOW_PX));
        }

        void refresh() {
            setItems(users.all());
        }

        private void setCompact(boolean compact) {
            detailColumns.forEach(column -> column.setVisible(!compact));
            summaryColumn.setVisible(compact);
        }

        static String roles(User user) {
            return user.roles().stream().sorted().collect(Collectors.joining(", "));
        }

        static int passkeys(User user) {
            return user.credentials().size();
        }

        /** The details of the compact column: the names, with roles and passkeys under them. */
        static class UserSummary extends Div {
            UserSummary(User user) {
                var displayName = user.displayName();
                var name = new Span(displayName == null || displayName.isBlank() || displayName.equals(user.username())
                        ? user.username() : displayName + " (" + user.username() + ")");
                name.getStyle().setFontWeight(Style.FontWeight.BOLD);
                var details = new Span(roles(user) + " · " + passkeys(user)
                        + (passkeys(user) == 1 ? " passkey" : " passkeys"));
                details.getStyle().setDisplay(Style.Display.BLOCK)
                        .setFontSize("0.875em")
                        .setColor(VaadinCssProps.TEXT_COLOR_SECONDARY.var());
                add(name, details);
                getStyle().setWhiteSpace(Style.WhiteSpace.NORMAL);
            }
        }

        /** Editing the user, sending their registration link, and removing them. */
        class RowActions extends HorizontalLayout {
            RowActions(User user) {
                add(new EditButton(user), new InviteButton(user, users, appName), new DeleteButton(user));
            }
        }

        class EditButton extends Button {
            EditButton(User user) {
                super(VaadinIcon.EDIT.create(), e -> new EditUserDialog(user).open());
                addThemeVariants(ButtonVariant.LUMO_TERTIARY);
                setAriaLabel("Edit " + user.username());
            }
        }

        class DeleteButton extends Button {
            DeleteButton(User user) {
                super(VaadinIcon.TRASH.create(), e -> change(() -> users.delete(user.username())));
                addThemeVariants(ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_TERTIARY);
                setAriaLabel("Delete " + user.username());
            }
        }
    }

    /** Changing an existing user's display name and roles. */
    class EditUserDialog extends Dialog {
        private final TextField displayName = new TextField("Display name");
        private final RolePicker roles = new RolePicker(auth.assignableRoles());

        EditUserDialog(User user) {
            setHeaderTitle("Edit " + user.username());
            displayName.setValue(user.displayName() == null ? "" : user.displayName());
            roles.setRoles(user.roles());
            if (users.isOnlyAdmin(user)) {
                roles.lockAdministrator();
            }
            var form = new ContentColumn(displayName, roles);
            add(form);
            getFooter().add(new Button("Cancel", e -> close()), new SaveButton(user, form));
        }

        class SaveButton extends FormButton {
            SaveButton(User user, Component form) {
                super("Save", form, () -> {
                    if (change(() -> users.updateProfile(user.username(), displayName.getValue(), roles.getRoles()))) {
                        close();
                    }
                });
            }
        }
    }

    /** A short explanatory strip above the grid. */
    static class StatusBanner extends Paragraph {
        StatusBanner(String text) {
            super(text);
            getStyle()
                    .setPadding(LumoProps.SPACE_S.var() + " " + LumoProps.SPACE_M.var())
                    .setBackground(LumoProps.CONTRAST_5PCT.var())
                    .setBorderRadius(LumoProps.BORDER_RADIUS_M.var())
                    .setMargin("0");
        }
    }

    /** Create a new person and immediately offer their registration link. */
    class AddUserForm extends Card {
        private final UsernameField username = new UsernameField();
        private final TextField displayName = new TextField("Display name");
        private final RolePicker roles = new RolePicker(auth.assignableRoles());
        private final CreateButton create = new CreateButton();

        AddUserForm() {
            setWidthFull();
            add(new HorizontalFloatLayout(username, displayName, roles, create));
        }

        private void create() {
            String name = username.getName();
            if (users.taken(name)) {
                Notification.show("A user named " + name + " already exists.");
                return;
            }
            if (!change(() -> users.ensureUser(name, displayName.getValue(), roles.getRoles()))) {
                return;
            }
            username.clear();
            // A required field just emptied for the next person is not an error yet
            username.setInvalid(false);
            displayName.clear();
            roles.clear();
            InviteButton.offer(users.find(name).orElseThrow(), users, InviteButton.DEFAULT_VALIDITY, appName);
        }

        /** Tells on each key press whether there is a name to create a user with. */
        class UsernameField extends TextField {
            UsernameField() {
                super("Username");
                setPattern("[a-zA-Z0-9._-]+");
                setMaxLength(32);
                setRequired(true);
                setValueChangeMode(ValueChangeMode.EAGER);
                addValueChangeListener(e -> create.setEnabled(Registration.USERNAME.matcher(getName()).matches()));
            }

            String getName() {
                return getValue().trim();
            }
        }

        /** Disabled until there is a username. */
        class CreateButton extends FormButton {
            CreateButton() {
                super("Create user & invite link", AddUserForm.this, AddUserForm.this::create);
                setEnabled(false);
            }
        }
    }
}
