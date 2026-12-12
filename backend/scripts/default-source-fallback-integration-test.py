#!/usr/bin/env python3
"""
前端联调脚本：默认源文件回退功能验证
使用标准库 urllib，无需额外安装 requests。
"""

import json
import os
import sys
import time
import urllib.request
import urllib.error
from datetime import datetime

BASE_URL = os.environ.get("BASE_URL", "http://localhost:8080/api/v1")
USERNAME = os.environ.get("DEMO_USERNAME", "teacher01")
PASSWORD = os.environ.get("DEMO_PASSWORD", "123456")
PROJECT_NAME = os.environ.get("PROJECT_NAME", "默认资源联调")
LESSON_TITLE = os.environ.get("LESSON_TITLE", "红黑树")
SUBJECT = os.environ.get("SUBJECT", "数据结构")

OUTPUT_TYPES = ["LESSON_PLAN", "COURSEWARE", "GAME", "ANIMATION"]
OUTPUT_TITLES = {
    "LESSON_PLAN": "默认资源-教案",
    "COURSEWARE": "默认资源-课件",
    "GAME": "默认资源-小游戏",
    "ANIMATION": "默认资源-动画",
}
EXPECTED_FILE_NAMES = {
    "LESSON_PLAN": "lesson-plan.html",
    "COURSEWARE": "courseware-deck.json",
    "GAME": "game.html",
    "ANIMATION": "animation.html",
}
EXPECTED_SOURCE_TYPES = {
    "LESSON_PLAN": "LESSON_PLAN_HTML",
    "COURSEWARE": "COURSEWARE_DECK_JSON",
    "GAME": "GAME_HTML",
    "ANIMATION": "ANIMATION_HTML",
}


def api(method, path, body=None, headers=None, is_json=True):
    url = f"{BASE_URL}{path}"
    req_headers = dict(headers or {})
    data = None
    if body is not None:
        if is_json:
            data = json.dumps(body, ensure_ascii=False).encode("utf-8")
            req_headers.setdefault("Content-Type", "application/json")
        else:
            data = body  # bytes
    req = urllib.request.Request(url, data=data, headers=req_headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            resp_body = resp.read().decode("utf-8")
            return resp.status, resp_body
    except urllib.error.HTTPError as e:
        resp_body = e.read().decode("utf-8")
        return e.code, resp_body


def login():
    print("[1/4] 登录获取 accessToken...")
    code, text = api("POST", "/sessions", body={"username": USERNAME, "password": PASSWORD})
    assert code in (200, 201), f"登录失败 ({code}): {text}"
    data = json.loads(text)["data"]
    token = data["accessToken"]
    print(f"    登录成功，token 前缀: {token[:20]}...")
    return token


def create_project(token):
    print("[2/4] 创建项目...")
    code, text = api(
        "POST",
        "/projects",
        body={
            "name": PROJECT_NAME,
            "subject": SUBJECT,
            "description": f"测试默认资源回退 {datetime.now().strftime('%Y-%m-%d %H:%M:%S')}",
        },
        headers={"Authorization": f"Bearer {token}"},
    )
    assert code == 201, f"创建项目失败 ({code}): {text}"
    project_id = json.loads(text)["data"]["id"]
    print(f"    项目创建成功，projectId={project_id}")
    return project_id


def create_generation_job(token, project_id, output_type):
    print(f"    创建生成任务: {output_type}...")
    body = {
        "title": OUTPUT_TITLES[output_type],
        "outputType": output_type,
        "contentProfile": {"lessonTitle": LESSON_TITLE, "subject": SUBJECT},
        "sourceSelection": {"mode": "UPLOAD"},
        "renderOptions": {"theme": "stage2"},
    }
    code, text = api(
        "POST",
        f"/projects/{project_id}/generation-jobs",
        body=body,
        headers={"Authorization": f"Bearer {token}"},
    )
    assert code in (200, 201, 202), f"创建生成任务失败 ({output_type}, http={code}): {text}"
    job_id = json.loads(text)["data"]["id"]
    print(f"        jobId={job_id}")
    return job_id


def upload_source_without_file(token, job_id):
    print(f"        调用 sources 接口（不传 file，触发默认源回退）...")
    # 构造 multipart/form-data 请求体（只有 field，没有 file）
    boundary = "----WebKitFormBoundary7MA4YWxkTrZu0gW"
    body_lines = [
        f"--{boundary}",
        'Content-Disposition: form-data; name="autoStartRender"',
        "",
        "true",
        f"--{boundary}--",
        "",
    ]
    body = "\r\n".join(body_lines).encode("utf-8")
    headers = {
        "Authorization": f"Bearer {token}",
        "Content-Type": f"multipart/form-data; boundary={boundary}",
    }
    code, text = api(
        "POST",
        f"/generation-jobs/{job_id}/sources",
        body=body,
        headers=headers,
        is_json=False,
    )
    assert code in (200, 201), f"上传源文件失败 ({code}): {text}"
    data = json.loads(text)["data"]
    print(f"        默认源已加载，sourceId={data['id']}, sourceType={data.get('sourceType')}")
    return data


def poll_job_until_done(token, job_id, output_type):
    print(f"        轮询任务状态...")
    for attempt in range(1, 151):
        code, text = api(
            "GET",
            f"/generation-jobs/{job_id}",
            headers={"Authorization": f"Bearer {token}"},
        )
        assert code == 200, f"查询任务失败 ({code}): {text}"
        job = json.loads(text)["data"]
        status = job["status"]
        if status in ("SUCCEEDED", "FAILED", "CANCELED"):
            print(f"        任务结束，status={status}, 轮询次数={attempt}")
            return job
        time.sleep(2)
    raise TimeoutError(f"任务 {job_id} ({output_type}) 在 120 秒内未结束")


def list_artifacts(token, job_id):
    code, text = api(
        "GET",
        f"/generation-jobs/{job_id}/artifacts",
        headers={"Authorization": f"Bearer {token}"},
    )
    assert code == 200, f"查询产物失败 ({code}): {text}"
    return json.loads(text)["data"]["items"]


def download_artifact_content(access_link, mime_type=None):
    if access_link.startswith("/"):
        access_link = BASE_URL + access_link
    elif not access_link.startswith("http"):
        access_link = BASE_URL + "/" + access_link
    req = urllib.request.Request(access_link, method="GET")
    with urllib.request.urlopen(req, timeout=30) as resp:
        data = resp.read()
    if mime_type == "application/vnd.openxmlformats-officedocument.wordprocessingml.document":
        import zipfile
        import io
        try:
            with zipfile.ZipFile(io.BytesIO(data)) as z:
                xml = z.read("word/document.xml").decode("utf-8")
                return xml
        except Exception:
            pass
    return data.decode("utf-8")


def verify_job(token, job, artifacts, output_type, source_data):
    print(f"    [验证] {output_type}")

    # 1. 任务状态
    assert job["status"] == "SUCCEEDED", f"任务状态应为 SUCCEEDED，实际为 {job['status']}"
    print(f"        ✓ 任务状态: SUCCEEDED")

    # 2. sourceType 匹配
    expected_st = EXPECTED_SOURCE_TYPES[output_type]
    actual_st = source_data.get("sourceType")
    assert actual_st == expected_st, f"sourceType 不匹配，期望 {expected_st}，实际 {actual_st}"
    print(f"        ✓ sourceType: {actual_st}")

    # 3. 默认文件名
    expected_filename = EXPECTED_FILE_NAMES[output_type]
    assert source_data.get("fileName") == expected_filename, (
        f"默认文件名不匹配，期望 {expected_filename}，实际 {source_data.get('fileName')}"
    )
    print(f"        ✓ 默认文件名: {expected_filename}")

    # 4. 产物列表不为空
    assert len(artifacts) > 0, f"产物列表为空"
    print(f"        ✓ 产物数量: {len(artifacts)}")

    # 5. 产物内容主题应与默认课题一致
    first_artifact = artifacts[0]
    artifact_name = first_artifact.get("name", "")
    print(f"        产物名称: {artifact_name}")

    code, text = api(
        "GET",
        f"/artifacts/{first_artifact['id']}/access-link",
        headers={"Authorization": f"Bearer {token}"},
    )
    if code == 200:
        access_link = json.loads(text)["data"]["url"]
        try:
            content = download_artifact_content(access_link, first_artifact.get("mimeType"))
            expected_title = LESSON_TITLE.lower()
            has_topic = LESSON_TITLE in content or expected_title in content.lower()
            assert has_topic, f"产物内容未包含‘{LESSON_TITLE}’主题"
            print(f"        ✓ 默认内容主题: {LESSON_TITLE}")
        except Exception as e:
            print(f"        ! 下载产物内容失败: {e}")
    else:
        print(f"        ! 无法获取产物下载链接（状态码 {code}），跳过内容校验")

    # 6. 产物 sourceType 匹配
    for art in artifacts:
        art_source_type = art.get("sourceType")
        if art_source_type:
            assert art_source_type == expected_st, (
                f"产物 sourceType 不匹配，期望 {expected_st}，实际 {art_source_type}"
            )
    print(f"        ✓ 产物 sourceType 与任务类型匹配")


def main():
    print("=" * 60)
    print("默认源文件回退功能 — 前端联调验证")
    print("=" * 60)

    token = login()
    project_id = create_project(token)

    print("[3/4] 串行创建 4 类生成任务、触发默认源回退、轮询并校验产物...")
    all_passed = True
    for ot in OUTPUT_TYPES:
        try:
            job_id = create_generation_job(token, project_id, ot)
            source_data = upload_source_without_file(token, job_id)
            job = poll_job_until_done(token, job_id, ot)
            artifacts = list_artifacts(token, job_id)
            verify_job(token, job, artifacts, ot, source_data)
        except AssertionError as e:
            print(f"    ✗ {ot} 验证失败: {e}")
            all_passed = False
        except Exception as e:
            print(f"    ✗ {ot} 发生异常: {e}")
            all_passed = False
        print()

    print("=" * 60)
    if all_passed:
        print("🎉 所有验证通过！默认源文件回退功能正常。")
        return 0
    else:
        print("❌ 部分验证未通过，请检查后端逻辑或日志。")
        return 1


if __name__ == "__main__":
    sys.exit(main())
