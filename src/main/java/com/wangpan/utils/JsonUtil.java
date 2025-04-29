package com.wangpan.utils;

import com.alibaba.fastjson.JSONObject;

import java.util.Map;
import java.util.Set;

public class JsonUtil {
    public static JSONObject getJson(Map<String, Object> map) {
        JSONObject json = new JSONObject();
        Set<String> keySet = map.keySet();
        for (String key : keySet) {
            Object value = map.get(key);
            json.put(key, value);
        }
        return json;
    }

}
