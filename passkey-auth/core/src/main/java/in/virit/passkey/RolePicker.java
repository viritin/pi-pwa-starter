package in.virit.passkey;

import com.vaadin.flow.component.checkbox.CheckboxGroup;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static in.virit.passkey.Texts.text;

/**
 * Checkboxes for the roles a user can be given: administrator, and those the
 * application lists in {@code passkey.roles}. The {@code user} role that
 * everyone has is implied, not offered.
 */
class RolePicker extends CheckboxGroup<String> {

    private final List<String> assignable;

    RolePicker(List<String> assignable) {
        super(text("roles"));
        this.assignable = assignable;
        setItems(assignable);
        setItemLabelGenerator(role -> role.equals(User.ADMIN) ? text("roles.admin") : role);
    }

    /** Shows the user's roles; one no longer configured stays visible, so saving does not drop it silently. */
    void setRoles(Set<String> roles) {
        var offered = new LinkedHashSet<>(assignable);
        offered.addAll(roles);
        offered.remove(User.USER);
        setItems(offered);
        var selected = new LinkedHashSet<>(roles);
        selected.remove(User.USER);
        setValue(selected);
    }

    Set<String> getRoles() {
        var roles = new LinkedHashSet<>(getValue());
        roles.add(User.USER);
        return roles;
    }

    /** The only administrator has to stay one. */
    void lockAdministrator() {
        setItemEnabledProvider(role -> !role.equals(User.ADMIN));
        setHelperText(text("roles.only-admin"));
    }
}
