package com.sunnytech.api.member;

import com.sunnytech.api.common.GeneratedId;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface MemberMapper {
  void insert(
      @Param("key") GeneratedId key,
      @Param("email") String email,
      @Param("passwordHash") String passwordHash,
      @Param("now") LocalDateTime now);
}
