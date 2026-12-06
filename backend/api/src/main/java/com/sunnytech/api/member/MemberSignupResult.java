package com.sunnytech.api.member;

record MemberSignupResult(
    long memberId, long accountId, long initialCashKrw, long availableCashKrw) {}
