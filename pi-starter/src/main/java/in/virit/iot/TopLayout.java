package in.virit.iot;

import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.dom.Style;
import com.vaadin.flow.router.Layout;
import jakarta.inject.Inject;
import org.vaadin.firitin.appframework.MobileMainLayout;
import org.vaadin.firitin.appframework.NavigationItem;
import in.virit.iot.pihelpers.auth.ViewAccess;
import in.virit.iot.pihelpers.AppInfo;
import in.virit.iot.pihelpers.diagnostics.IncidentOverlay;

/**
 * The application's frame; {@code @Layout} makes it every route's layout except
 * the standalone sign-in pages ({@code autoLayout = false}). Who may open which
 * view is up to {@link ViewAccess}, which reads the views' access annotations; the
 * layout only shapes the menu by it. With {@code starter.auth.enabled} on, the
 * views need a sign-in, except the front page.
 */
@Layout
public class TopLayout extends MobileMainLayout {

    private final ViewAccess access;
    private final String appName;

    @Inject
    public TopLayout(IncidentOverlay incidentOverlay, ViewAccess access, AppInfo appInfo) {
        this.access = access;
        this.appName = appInfo.name();
        setBodyScrolling(true);
        // Each view carries its own heading
        setViewTitleVisible(false);
        addNavbarHelper(incidentOverlay);
    }

    /** The menu offers what the visitor may open, and of the sign-in pages the one that makes sense now. */
    @Override
    protected boolean checkAccess(NavigationItem item) {
        return access.inMenu(item.getNavigationTarget());
    }

    @Override
    protected Object getDrawerHeader() {
        return new Brand(appName);
    }

    /** Application name and tagline at the top of the drawer. */
    static class Brand extends Div {
        Brand(String appName) {
            getStyle().setDisplay(Style.Display.GRID).setGap(".4rem").setPadding("2rem 1rem").setTextAlign(Style.TextAlign.CENTER);
            add(new AppName(appName), new Span("Small device. Your ideas."));
        }

        static class AppName extends Span {
            AppName(String name) {
                super(name);
                getStyle().setFontSize("1.5rem").setFontWeight(Style.FontWeight.BOLD);
            }
        }
    }
}
