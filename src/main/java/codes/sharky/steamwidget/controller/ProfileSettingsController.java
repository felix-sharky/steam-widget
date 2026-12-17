package codes.sharky.steamwidget.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.view.RedirectView;

/**
 * The page settings used to live at /u/{steamId}/settings. They moved to the account page; this
 * keeps old links and bookmarks working.
 */
@Controller
public class ProfileSettingsController {

    @GetMapping("/u/{steamId}/settings")
    public ModelAndView settingsMoved() {
        return new ModelAndView(new RedirectView("/account.html#profile-page"));
    }
}
