package com.wangpan.entity.dto;

import com.wangpan.entity.pojo.User;
import lombok.Data;

@Data
public class SessionWebUserDto {
    private String nickName;
    private String userId;
    private String avatar;

    public SessionWebUserDto(User user) {
        this.nickName = user.getNickName();
        this.userId= String.valueOf(user.getUserId());
        this.avatar = user.getAvatar();
    }

    public SessionWebUserDto() {

    }
}
