package com.linfan.gaokao.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.linfan.gaokao.common.BizException;
import com.linfan.gaokao.common.Constants;
import com.linfan.gaokao.user.dto.ProfileUpdateRequest;
import com.linfan.gaokao.user.dto.StudentProfileVO;
import com.linfan.gaokao.user.entity.StudentProfile;
import com.linfan.gaokao.user.entity.SysUser;
import com.linfan.gaokao.user.mapper.StudentProfileMapper;
import com.linfan.gaokao.user.mapper.SysUserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考生档案服务。考生本人可读写；家长仅能读取已绑定考生的档案。
 */
@Service
public class ProfileService {

    private final StudentProfileMapper profileMapper;
    private final SysUserMapper userMapper;
    private final ParentService parentService;

    public ProfileService(StudentProfileMapper profileMapper,
                          SysUserMapper userMapper,
                          ParentService parentService) {
        this.profileMapper = profileMapper;
        this.userMapper = userMapper;
        this.parentService = parentService;
    }

    /**
     * 查询本人档案。
     */
    public StudentProfileVO getMyProfile(Long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(401, "用户不存在");
        }
        if (!Constants.ROLE_STUDENT.equals(user.getRole())) {
            throw new BizException(403, "仅考生可查看本人档案");
        }
        return StudentProfileVO.from(findProfile(userId));
    }

    /**
     * 更新本人档案。
     */
    @Transactional(rollbackFor = Exception.class)
    public StudentProfileVO updateMyProfile(Long userId, ProfileUpdateRequest req) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(401, "用户不存在");
        }
        if (!Constants.ROLE_STUDENT.equals(user.getRole())) {
            throw new BizException(403, "仅考生可修改本人档案");
        }

        StudentProfile profile = findProfile(userId);
        if (profile == null) {
            profile = new StudentProfile();
            profile.setUserId(userId);
        }
        profile.setRealName(req.getRealName());
        profile.setProvince(req.getProvince());
        profile.setExamYear(req.getExamYear());
        profile.setCategory(req.getCategory());
        profile.setSubjectChoice(req.getSubjectChoice());
        profile.setScore(req.getScore());
        profile.setRankNo(req.getRankNo());
        profile.setTargetBatch(req.getTargetBatch());
        profile.setPreferredProvinces(req.getPreferredProvinces());
        profile.setPreferredMajors(req.getPreferredMajors());
        profile.setPreferredCities(req.getPreferredCities());
        profile.setMaxTuition(req.getMaxTuition());
        profile.setPreferenceNote(req.getPreferenceNote());

        if (profile.getId() == null) {
            profileMapper.insert(profile);
        } else {
            profileMapper.updateById(profile);
        }
        return StudentProfileVO.from(profile);
    }

    /**
     * 家长查看已绑定考生的档案（只读）。
     */
    public StudentProfileVO getStudentProfileForParent(Long parentUserId, Long studentUserId) {
        if (!parentService.isBound(parentUserId, studentUserId)) {
            throw new BizException(403, "未绑定该考生，无权查看");
        }
        return StudentProfileVO.from(findProfile(studentUserId));
    }

    private StudentProfile findProfile(Long userId) {
        return profileMapper.selectOne(
                new LambdaQueryWrapper<StudentProfile>().eq(StudentProfile::getUserId, userId));
    }
}
