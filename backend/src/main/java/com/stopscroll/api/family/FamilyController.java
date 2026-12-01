package com.stopscroll.api.family;

import com.stopscroll.api.account.AccountResponse;
import com.stopscroll.api.account.AccountService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class FamilyController {
    private final AccountService accountService;
    private final FamilyService familyService;

    public FamilyController(AccountService accountService, FamilyService familyService) {
        this.accountService = accountService;
        this.familyService = familyService;
    }

    @GetMapping("/family/children")
    public List<ChildResponse> children(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        return familyService.getChildren(accountService.authenticate(authorization));
    }

    @PostMapping("/family/children")
    @ResponseStatus(HttpStatus.CREATED)
    public ChildResponse createChild(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody CreateChildRequest request
    ) {
        return familyService.createChild(accountService.authenticate(authorization), request);
    }

    @GetMapping("/family/children/{childId}/scores")
    public List<ChildScoreResponse> childScores(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable long childId,
            @RequestParam(defaultValue = "7") int days
    ) {
        return familyService.getChildScores(accountService.authenticate(authorization), childId, days);
    }

    @PostMapping("/me/scores")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveMyScores(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody List<DailyScoreRequest> scores
    ) {
        familyService.saveMyScores(accountService.authenticate(authorization), scores);
    }

    @GetMapping("/family/children/{childId}/usage")
    public List<AppUsageResponse> childUsage(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable long childId,
            @RequestParam String date
    ) {
        return familyService.getChildUsage(accountService.authenticate(authorization), childId, date);
    }

    @PostMapping("/me/usage")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void syncMyUsage(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody AppUsageSyncRequest request
    ) {
        familyService.syncMyUsage(accountService.authenticate(authorization), request);
    }

    @GetMapping("/family/children/{childId}/limits")
    public List<AppLimitResponse> childLimits(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable long childId
    ) {
        return familyService.getChildLimits(accountService.authenticate(authorization), childId);
    }

    @PutMapping("/family/children/{childId}/limits")
    public AppLimitResponse saveChildLimit(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable long childId,
            @RequestBody AppLimitRequest request
    ) {
        return familyService.saveChildLimit(accountService.authenticate(authorization), childId, request);
    }

    @DeleteMapping("/family/children/{childId}/limits")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteChildLimit(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable long childId,
            @RequestParam String packageName
    ) {
        familyService.deleteChildLimit(accountService.authenticate(authorization), childId, packageName);
    }

    @GetMapping("/me/limits")
    public List<AppLimitResponse> myLimits(
            @RequestHeader(value = "Authorization", required = false) String authorization
    ) {
        AccountResponse account = accountService.authenticate(authorization);
        return familyService.getMyLimits(account);
    }
}
