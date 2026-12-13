package com.mudlog.data.model

/** 字段类型：数字、文本、计算派生（CALC 不落库，渲染时由 CalcEngine 实时算出） */
enum class FieldType { NUMBER, TEXT, CALC }