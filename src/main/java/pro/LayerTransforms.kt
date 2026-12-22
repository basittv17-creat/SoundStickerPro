package pro
/** Pure transforms shared by touch gestures and numeric editor controls. */
object LayerTransforms {
 fun move(layer:EditorLayer,x:Float,y:Float):EditorLayer {if(layer.locked||!x.isFinite()||!y.isFinite())return layer;return layer.copy(x=x.coerceIn(-0.5f,1.5f),y=y.coerceIn(-0.5f,1.5f))}
 fun pinch(layer:EditorLayer,scaleRatio:Float,rotationDelta:Float):EditorLayer {if(layer.locked||!scaleRatio.isFinite()||scaleRatio<=0f||!rotationDelta.isFinite())return layer;return layer.copy(scale=(layer.scale*scaleRatio).coerceIn(0.05f,10f),rotation=normalizeRotation(layer.rotation+rotationDelta))}
 fun normalizeRotation(value:Float):Float {if(!value.isFinite())return 0f;var result=value%360f;if(result>180f)result-=360f;if(result < -180f)result+=360f;return result}
}
