package com.zhitu.controller;
import com.zhitu.common.ApiResponse;import com.zhitu.service.JobInsightService;import org.springframework.web.bind.annotation.*;import java.util.*;
@RestController @RequestMapping("/api/jobs") public class JobController {private final JobInsightService service;public JobController(JobInsightService s){service=s;}
 @PostMapping("/parse-all")public ApiResponse<Map<String,Object>>parseAll(){return ApiResponse.ok("批量解析完成",service.parseAll());}
 @PostMapping("/{id}/parse")public ApiResponse<Map<String,Object>>parse(@PathVariable long id){return ApiResponse.ok(service.parse(id));}
 @GetMapping public ApiResponse<List<Map<String,Object>>>jobs(@RequestParam(defaultValue="200")int limit){return ApiResponse.ok(service.jobs(limit));}
 @GetMapping("/roles/{id}")public ApiResponse<Map<String,Object>>role(@PathVariable long id){return ApiResponse.ok(service.role(id));}}
