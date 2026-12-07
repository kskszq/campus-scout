package com.campusscout.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.campusscout.dto.LoginFormDTO;
import com.campusscout.dto.Result;
import com.campusscout.entity.User;

import javax.servlet.http.HttpSession;

/**
 * <p>
 *  服务类
 * </p>
 */
public interface IUserService extends IService<User> {

    Result sendCode(String phone, HttpSession session);

    Result login(LoginFormDTO loginForm, HttpSession session);

    Result sign();

    Result signCount();

}
