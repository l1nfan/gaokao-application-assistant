package com.linfan.gaokao.user.controller;

import com.linfan.gaokao.common.Result;
import com.linfan.gaokao.common.UserContext;
import com.linfan.gaokao.user.dto.ProfileUpdateRequest;
import com.linfan.gaokao.user.dto.StudentProfileVO;
import com.linfan.gaokao.user.service.ProfileService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 考生档案接口（考生本人读写）。
 */
@RestController
@RequestMapping("/api/user/profile")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping
    public Result<StudentProfileVO> myProfile() {
        return Result.ok(profileService.getMyProfile(UserContext.getUserId()));
    }

    @PutMapping
    public Result<StudentProfileVO> update(@Valid @RequestBody ProfileUpdateRequest req) {
        return Result.ok(profileService.updateMyProfile(UserContext.getUserId(), req));
    }
}
