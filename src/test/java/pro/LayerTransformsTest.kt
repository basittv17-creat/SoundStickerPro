package pro
import org.junit.Assert.assertEquals
import org.junit.Test
class LayerTransformsTest {
 @Test fun moveIsBounded(){val v=LayerTransforms.move(EditorLayer("a",LayerKind.TEXT,""),2f,-1f);assertEquals(1.5f,v.x);assertEquals(-0.5f,v.y)}
 @Test fun pinchScalesAndRotates(){val v=LayerTransforms.pinch(EditorLayer("a",LayerKind.IMAGE,"x",scale=2f,rotation=170f),2f,30f);assertEquals(4f,v.scale);assertEquals(-160f,v.rotation)}
 @Test fun lockedLayerIsUnchanged(){val a=EditorLayer("a",LayerKind.TEXT,"",locked=true);assertEquals(a,LayerTransforms.move(a,1f,2f));assertEquals(a,LayerTransforms.pinch(a,2f,20f))}
}
