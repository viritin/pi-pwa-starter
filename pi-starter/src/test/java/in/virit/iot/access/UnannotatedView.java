package in.virit.iot.access;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.Route;

/** For the access tests: says nothing about who may open it. */
@Route(value = "test-unannotated", autoLayout = false)
public class UnannotatedView extends Div {
}
