package in.virit.passkey;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.dom.Style;

/** The default {@link SignInHeader}: the application's icon and name, as far as they are configured. */
public class AppHeader implements SignInHeader {

    /** An icon by this prefix is one of Vaadin's, like in {@code @Menu}; any other is an address. */
    private static final String VAADIN_ICON = "vaadin:";

    private final PasskeySettings settings;

    public AppHeader(PasskeySettings settings) {
        this.settings = settings;
    }

    @Override
    public Component create() {
        if (settings.appName().isEmpty() && settings.appIcon().isEmpty()) {
            return null;
        }
        return new Brand();
    }

    private class Brand extends Div {
        Brand() {
            getStyle().setDisplay(Style.Display.FLEX).setFlexDirection(Style.FlexDirection.COLUMN)
                    .setAlignItems(Style.AlignItems.CENTER).setGap(".75rem")
                    .setMarginBottom("1rem").setTextAlign(Style.TextAlign.CENTER);
            settings.appIcon().ifPresent(icon -> add(icon.startsWith(VAADIN_ICON)
                    ? new VaadinIcon(icon.substring(VAADIN_ICON.length())) : new AppImage(icon)));
            settings.appName().ifPresent(name -> add(new Name(name)));
        }
    }

    private static class VaadinIcon extends Icon {
        VaadinIcon(String name) {
            super(name);
            setSize("3rem");
        }
    }

    private static class AppImage extends Image {
        AppImage(String address) {
            // The name next to it says the same
            super(address, "");
            setHeight("4rem");
            setMaxWidth("100%");
        }
    }

    private static class Name extends Span {
        Name(String name) {
            super(name);
            getStyle().setFontSize("1.5rem").setFontWeight(Style.FontWeight.BOLD);
        }
    }
}
