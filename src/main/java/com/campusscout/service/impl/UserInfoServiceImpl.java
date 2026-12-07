package com.campusscout.service.impl;

import com.campusscout.entity.UserInfo;
import com.campusscout.mapper.UserInfoMapper;
import com.campusscout.service.IUserInfoService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;

/**
 * <p>
 *  服务实现类
 * </p>
 */
@Service
public class UserInfoServiceImpl extends ServiceImpl<UserInfoMapper, UserInfo> implements IUserInfoService {

}
