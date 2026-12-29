package demo;

import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.page.AppShellConfigurator;
import com.vaadin.flow.component.page.Push;
import com.vaadin.flow.theme.aura.Aura;

/** The theme belongs here rather than on the layout, so that the sign-in pages get it too. */
@StyleSheet(Aura.STYLESHEET)
@Push
public class AppShell implements AppShellConfigurator {
}
