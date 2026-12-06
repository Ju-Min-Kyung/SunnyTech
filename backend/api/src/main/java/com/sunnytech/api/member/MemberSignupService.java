package com.sunnytech.api.member;

import com.sunnytech.api.account.AccountMapper;
import com.sunnytech.api.common.ApiException;
import com.sunnytech.api.common.GeneratedId;
import com.sunnytech.api.ledger.LedgerMapper;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class MemberSignupService {
  private static final long INITIAL_CASH_KRW = 10_000_000L;
  private static final long MAX_API_ID = 9_007_199_254_740_991L;
  private static final Pattern MYSQL_EMAIL_KEY =
      Pattern.compile("(?i)\\bfor key '(?:[^'.]+\\.)?uk_member_email'$");
  private static final Pattern H2_EMAIL_KEY =
      Pattern.compile(
          "(?i)^Unique index or primary key violation: \"PUBLIC\\.UK_MEMBER_EMAIL(?:_INDEX_[0-9]+)? ON ");

  private final MemberMapper memberMapper;
  private final AccountMapper accountMapper;
  private final LedgerMapper ledgerMapper;

  MemberSignupService(
      MemberMapper memberMapper, AccountMapper accountMapper, LedgerMapper ledgerMapper) {
    this.memberMapper = memberMapper;
    this.accountMapper = accountMapper;
    this.ledgerMapper = ledgerMapper;
  }

  @Transactional
  public MemberSignupResult createMember(String email, String passwordHash) {
    LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
    GeneratedId member = new GeneratedId();
    try {
      memberMapper.insert(member, email, passwordHash, now);
    } catch (DuplicateKeyException exception) {
      if (isDuplicateEmail(exception)) {
        throw new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_EXISTS", "이미 가입된 이메일입니다.");
      }
      throw exception;
    }

    long memberId = apiId(member);
    GeneratedId account = new GeneratedId();
    accountMapper.insertUserAccount(account, memberId, now);
    long accountId = apiId(account);

    // 계좌당 초기 지급은 한 번만 허용하며, 잔액은 원장에 기록한 금액으로 같은 트랜잭션에서 갱신한다.
    GeneratedId event = new GeneratedId();
    ledgerMapper.insertInitialCreditEvent(event, accountId, now);
    ledgerMapper.insertInitialCashEntry(event.getId(), accountId, INITIAL_CASH_KRW, now);
    if (accountMapper.applyInitialCredit(accountId, INITIAL_CASH_KRW, now) != 1) {
      throw new IllegalStateException("The new account did not receive its initial credit");
    }
    return new MemberSignupResult(memberId, accountId, INITIAL_CASH_KRW, INITIAL_CASH_KRW);
  }

  private static long apiId(GeneratedId key) {
    long id = key.getId();
    if (id <= 0 || id > MAX_API_ID) {
      throw new IllegalStateException("Generated ID is outside the API range");
    }
    return id;
  }

  private static boolean isDuplicateEmail(DuplicateKeyException exception) {
    if (!(exception.getMostSpecificCause() instanceof SQLException sqlException)) {
      return false;
    }
    String message = sqlException.getMessage();
    return (sqlException.getErrorCode() == 1062 && MYSQL_EMAIL_KEY.matcher(message).find())
        || (sqlException.getErrorCode() == 23505 && H2_EMAIL_KEY.matcher(message).find());
  }
}
