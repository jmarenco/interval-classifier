package general;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class ClusterReductor
{
	private Map<Cluster,Double> _solution;
	
	public ClusterReductor(Map<Cluster,Double> solution)
	{
		_solution = solution;
	}
	
	public static Map<Cluster,Double> reduce(Map<Cluster,Double> solution)
	{
		return new ClusterReductor(solution).reduce();
	}
	
	public Map<Cluster,Double> reduce()
	{
		Map<Cluster,Double> ret = new HashMap<Cluster,Double>();
		
		for(Cluster cluster: _solution.keySet())
			ret.put(reduce(cluster), _solution.get(cluster));
		
		return ret;
	}
	
	private Cluster reduce(Cluster cluster)
	{
		// Sort points in ascdending distance to the cluster border
		ArrayList<Point> points = new ArrayList<Point>(cluster.getPoints());
		Map<Point,Double> dist = distanceToBorder(cluster);
		Collections.sort(points, (i,j) -> (int)Math.signum(dist.get(i) - dist.get(j)));

		// Construct a cluster by removing points covered by other clusters
		Cluster ret = new Cluster();
		for(Point point: points) if( multiCovered(point) == false )
			ret.add(point);
		
		return ret;
	}
	
	private Map<Point,Double> distanceToBorder(Cluster cluster)
	{
		Map<Point,Double> ret = new HashMap<Point,Double>();
		
		for(Point point: cluster.getPoints())
			ret.put(point, distanceToBorder(point,cluster));
		
		return ret;
	}
	
	private double distanceToBorder(Point point, Cluster cluster)
	{
		double ret = Double.MAX_VALUE;
		
		for(int t=0; t<point.getDimension(); ++t)
		{
			double toMin = Math.abs(point.get(t) - cluster.min(t));
			double toMax = Math.abs(point.get(t) - cluster.max(t));
			
			ret = Math.min(ret, Math.min(toMin, toMax));
		}

		return ret;
	}
	
	private boolean multiCovered(Point point)
	{
		return _solution.keySet().stream().filter(c -> c.getClassID() == point.getClassID() && c.covers(point)).count() >= 2;
	}
}
