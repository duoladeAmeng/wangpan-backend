package com.wangpan.utils;

import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.RandomStringUtils;

public class StringUtil {

    public static final String getRandomNumber(Integer count) {
        return RandomStringUtils.random(count, false, true);
    }
    public static final String getRandomString(Integer count) {
        return RandomStringUtils.random(count, true, true);
    }
    public static boolean isEmpty(String str) {

        if (null == str || "".equals(str) || "null".equals(str) || "\u0000".equals(str)) {
            return true;
        } else if ("".equals(str.trim())) {
            return true;
        }
        return false;
    }
    public static String encodeByMD5(String originString) {
        return StringUtil.isEmpty(originString) ? null : DigestUtils.md5Hex(originString);
    }

}
