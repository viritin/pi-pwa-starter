package demo;

import com.vaadin.flow.component.applayout.AppLayout;
import com.vaadin.flow.component.applayout.DrawerToggle;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.sidenav.SideNav;
import com.vaadin.flow.component.sidenav.SideNavItem;
import com.vaadin.flow.router.AfterNavigationEvent;
import com.vaadin.flow.router.AfterNavigationObserver;
import com.vaadin.flow.router.Layout;
import com.vaadin.flow.server.auth.AnonymousAllowed;
import com.vaadin.flow.server.menu.MenuConfiguration;
import com.vaadin.flow.server.menu.MenuEntry;
import in.virit.passkey.ViewAccess;

/** The frame for all views, also the library's Users and My account. */
@AnonymousAllowed
@Layout
public class MainLayout extends AppLayout implements AfterNavigationObserver {

    private final ViewAccess access;
    private final Navigation navigation = new Navigation();

    public MainLayout(ViewAccess access) {
        this.access = access;
        addToNavbar(new DrawerToggle(), new H2("Guestbook"));
        addToDrawer(navigation);
    }

    @Override
    public void afterNavigation(AfterNavigationEvent event) {
        navigation.refresh();
    }

    /** The views annotated with {@code @Menu} that the visitor may open. */
    class Navigation extends SideNav {
        void refresh() {
            removeAll();
            MenuConfiguration.getMenuEntries().stream()
                    .filter(entry -> access.inMenu(entry.menuClass()))
                    .forEach(entry -> addItem(new Item(entry)));
        }

        class Item extends SideNavItem {
            Item(MenuEntry entry) {
                super(access.menuText(entry.menuClass(), entry.title()), entry.menuClass(), new Icon(entry.icon().substring("vaadin:".length())));
            }
        }
    }
}
