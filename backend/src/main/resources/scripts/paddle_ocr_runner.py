#!/usr/bin/env python3
import argparse
import inspect
import json
import sys


def _to_bool(raw: str) -> bool:
    return str(raw).strip().lower() in {"1", "true", "yes", "y", "on"}


def _iterable_or_empty(value):
    if value is None or isinstance(value, (str, bytes, dict)):
        return []
    return value


def _has_items(value):
    if value is None or isinstance(value, (str, bytes, dict)):
        return False
    try:
        return len(value) > 0
    except Exception:
        try:
            iter(value)
            return True
        except Exception:
            return False


def _safe_get(value, index):
    if value is None:
        return None
    try:
        return value[index]
    except Exception:
        return None


def _create_ocr(args):
    try:
        from paddleocr import PaddleOCR
    except Exception as exc:
        raise RuntimeError(
            "PaddleOCR python package is not available. "
            "Install paddleocr and paddlepaddle, or set PADDLE_OCR_PYTHON_COMMAND/PADDLE_OCR_SCRIPT_PATH correctly."
        ) from exc

    signature = inspect.signature(PaddleOCR.__init__)
    accepted = set(signature.parameters.keys())
    kwargs = {}

    if "use_angle_cls" in accepted:
        kwargs["use_angle_cls"] = _to_bool(args.use_angle_cls)
    if "lang" in accepted and args.lang:
        kwargs["lang"] = args.lang
    if "show_log" in accepted:
        kwargs["show_log"] = False
    if "det_model_dir" in accepted and args.det_model_dir:
        kwargs["det_model_dir"] = args.det_model_dir
    if "rec_model_dir" in accepted and args.rec_model_dir:
        kwargs["rec_model_dir"] = args.rec_model_dir
    if "cls_model_dir" in accepted and args.cls_model_dir:
        kwargs["cls_model_dir"] = args.cls_model_dir

    try:
        return PaddleOCR(**kwargs)
    except ModuleNotFoundError:
        raise
    except Exception as exc:
        raise RuntimeError(f"PaddleOCR initialization failed: {exc}") from exc


def _normalize_coords(raw_points):
    coords = []
    for point in _iterable_or_empty(raw_points):
        if point is None or isinstance(point, (str, bytes, dict)):
            continue
        try:
            if len(point) < 2:
                continue
            x = int(round(float(point[0])))
            y = int(round(float(point[1])))
            coords.append({"x": x, "y": y})
        except Exception:
            continue
    return coords


def _bbox_from_coords(coords):
    if not coords:
        return None
    xs = [point["x"] for point in coords]
    ys = [point["y"] for point in coords]
    min_x = min(xs)
    max_x = max(xs)
    min_y = min(ys)
    max_y = max(ys)
    return {
        "x": min_x,
        "y": min_y,
        "width": max_x - min_x,
        "height": max_y - min_y,
    }


def _append_block(blocks, block_index, text, coords, confidence=None):
    if text is None or not str(text).strip():
        return
    clean_coords = _normalize_coords(coords)
    blocks.append(
        {
            "blockIndex": block_index,
            "text": str(text).strip(),
            "bbox": _bbox_from_coords(clean_coords),
            "coordinates": clean_coords,
            "confidence": confidence,
        }
    )


def _unwrap_result_item(item):
    if isinstance(item, dict):
        if isinstance(item.get("res"), dict):
            return item.get("res")
        return item
    json_result = getattr(item, "json", None)
    if isinstance(json_result, dict) and isinstance(json_result.get("res"), dict):
        return json_result.get("res")
    return item


def _normalize_blocks(result):
    blocks = []

    if isinstance(result, list):
        for item in result:
            item = _unwrap_result_item(item)
            if isinstance(item, list):
                for line in item:
                    if (
                        isinstance(line, list)
                        and len(line) >= 2
                        and _has_items(line[0])
                    ):
                        text = None
                        confidence = None
                        if _has_items(line[1]):
                            text = line[1][0]
                            if len(line[1]) > 1:
                                try:
                                    confidence = float(line[1][1])
                                except Exception:
                                    confidence = None
                        elif isinstance(line[1], str):
                            text = line[1]
                        _append_block(blocks, len(blocks) + 1, text, line[0], confidence)
            elif isinstance(item, dict):
                rec_texts = item.get("rec_texts")
                rec_polys = item.get("rec_polys")
                dt_polys = item.get("dt_polys")
                rec_scores = item.get("rec_scores")
                polys = rec_polys if _has_items(rec_polys) else dt_polys
                if _has_items(rec_texts) and _has_items(polys):
                    for index, (text, poly) in enumerate(zip(rec_texts, polys), start=1):
                        confidence = None
                        score = _safe_get(rec_scores, index - 1)
                        if score is not None:
                            try:
                                confidence = float(score)
                            except Exception:
                                confidence = None
                        _append_block(blocks, len(blocks) + 1, text, poly, confidence)
                else:
                    text = item.get("text")
                    coordinates = item.get("coordinates")
                    if text is not None and coordinates is not None:
                        _append_block(
                            blocks,
                            len(blocks) + 1,
                            text,
                            coordinates,
                            item.get("confidence"),
                        )

    if not blocks and isinstance(result, dict) and "blocks" in result:
        for item in _iterable_or_empty(result.get("blocks")):
            if not isinstance(item, dict):
                continue
            _append_block(
                blocks,
                item.get("blockIndex") or len(blocks) + 1,
                item.get("text"),
                item.get("coordinates"),
                item.get("confidence"),
            )

    return blocks


def _call_predict(ocr, image_path, use_angle_cls):
    predict = getattr(ocr, "predict", None)
    if not callable(predict):
        return None

    kwargs = {}
    try:
        signature = inspect.signature(predict)
        if "use_textline_orientation" in signature.parameters:
            kwargs["use_textline_orientation"] = _to_bool(use_angle_cls)
    except (TypeError, ValueError):
        kwargs = {}

    try:
        return predict(image_path, **kwargs)
    except TypeError as exc:
        if kwargs:
            try:
                return predict(image_path)
            except TypeError:
                raise RuntimeError(f"PaddleOCR predict() call failed: {exc}") from exc
        raise RuntimeError(f"PaddleOCR predict() call failed: {exc}") from exc
    except Exception as exc:
        raise RuntimeError(f"PaddleOCR predict() call failed: {exc}") from exc


def _call_legacy_ocr(ocr, image_path, use_angle_cls):
    legacy_ocr = getattr(ocr, "ocr", None)
    if not callable(legacy_ocr):
        raise RuntimeError("PaddleOCR runtime does not expose a supported OCR method")

    supports_cls = True
    try:
        signature = inspect.signature(legacy_ocr)
        supports_cls = "cls" in signature.parameters or any(
            parameter.kind == inspect.Parameter.VAR_KEYWORD
            for parameter in signature.parameters.values()
        )
    except (TypeError, ValueError):
        supports_cls = True

    try:
        if supports_cls:
            return legacy_ocr(image_path, cls=_to_bool(use_angle_cls))
        return legacy_ocr(image_path)
    except TypeError as exc:
        raise RuntimeError(f"PaddleOCR ocr() call failed: {exc}") from exc
    except Exception as exc:
        raise RuntimeError(f"PaddleOCR ocr() call failed: {exc}") from exc


def _run_ocr(ocr, image_path, use_angle_cls):
    # PaddleOCR 3.x exposes `predict()` as the supported entrypoint. Keep `ocr()`
    # only as a legacy fallback for older runtimes that do not implement predict.
    result = _call_predict(ocr, image_path, use_angle_cls)
    if result is not None:
        return result
    return _call_legacy_ocr(ocr, image_path, use_angle_cls)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("image_path")
    parser.add_argument("--lang", default="ch")
    parser.add_argument("--use-angle-cls", default="true")
    parser.add_argument("--det-model-dir", default="")
    parser.add_argument("--rec-model-dir", default="")
    parser.add_argument("--cls-model-dir", default="")
    args = parser.parse_args()

    try:
        ocr = _create_ocr(args)
        result = _run_ocr(ocr, args.image_path, args.use_angle_cls)
        blocks = _normalize_blocks(result)
        payload = {
            "text": "\n".join(block["text"] for block in blocks),
            "blocks": blocks,
        }
        print(json.dumps(payload, ensure_ascii=False))
    except ModuleNotFoundError as exc:
        if getattr(exc, "name", "") == "paddle":
            print(
                "paddlepaddle python package is not available in the selected Python environment.",
                file=sys.stderr,
            )
            sys.exit(2)
        print(str(exc), file=sys.stderr)
        sys.exit(2)
    except Exception as exc:
        print(str(exc), file=sys.stderr)
        sys.exit(2)


if __name__ == "__main__":
    main()
