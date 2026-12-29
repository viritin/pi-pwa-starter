package in.virit.iot.access;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;

/** For the access tests: open to one of the application's own roles, and outside its layout. */
@RolesAllowed("operator")
@Route(value = "test-operator", autoLayout = false)
public class OperatorView extends Div {
}
