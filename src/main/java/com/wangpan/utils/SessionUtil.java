package com.wangpan.utils;

import com.wangpan.constants.Constants;
import com.wangpan.entity.dto.SessionShareDto;
import com.wangpan.entity.dto.SessionWebUserDto;

import javax.servlet.http.HttpSession;

public class SessionUtil {
    public static SessionWebUserDto getSessionUser(HttpSession session) {
        return (SessionWebUserDto) session.getAttribute(Constants.SESSION_KEY);
    }


   public static SessionShareDto getSessionShareFromSession(HttpSession session, String shareId) {
        SessionShareDto sessionShareDto = (SessionShareDto) session.getAttribute(Constants.SESSION_SHARE_KEY + shareId);
        return sessionShareDto;
    }
}
